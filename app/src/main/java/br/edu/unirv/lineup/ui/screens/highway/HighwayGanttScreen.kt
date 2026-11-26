package br.edu.unirv.lineup.ui.screens.highway

import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.unirv.lineup.data.model.HighwayCargoItem
import br.edu.unirv.lineup.data.model.HighwayDirection
import br.edu.unirv.lineup.data.model.HighwayLine
import br.edu.unirv.lineup.data.model.QuarterHour
import br.edu.unirv.lineup.data.model.RegisteredTruck
import br.edu.unirv.lineup.data.model.TruckSchedule
import br.edu.unirv.lineup.ui.components.ConfirmDeleteDialog
import br.edu.unirv.lineup.ui.components.PortSelect
import br.edu.unirv.lineup.ui.theme.DangerZoneRed
import br.edu.unirv.lineup.ui.theme.OceanPrimary
import br.edu.unirv.lineup.ui.viewmodel.MainViewModel

internal val TruckBarGreen = Color(0xFF16A34A)

/** Alvo do diálogo de agendamento: criação (com pré-seleções) ou edição de um agendamento existente. */
internal sealed interface AppointmentTarget {
    data class New(val lineCode: String?, val day: Int, val startSlot: Int = 32) : AppointmentTarget
    data class Edit(val schedule: TruckSchedule) : AppointmentTarget
}

// ============================================================================
// RF017 — Gantt Rodoviário de 180 Docas (HighwayGanttScreen)
// ============================================================================
@Composable
fun HighwayGanttScreen(vm: MainViewModel) {
    var target by remember { mutableStateOf<AppointmentTarget?>(null) }
    val day = vm.selectedHighwayDay

    HighwayFeedbackHost(vm, suppress = target != null) {
        Column(Modifier.fillMaxSize()) {
            // 1. Cabeçalho & KPIs
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Gantt Rodoviário (180 Docas)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Intervalos de 15 min • Dias 1 a 30", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    }
                    Button(onClick = { vm.clearMessages(); target = AppointmentTarget.New(null, day) },
                        enabled = !vm.isLoading && vm.registeredTrucks.isNotEmpty()) { Text("Novo +") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HighwayKpi("Docas", "${vm.highwayLines.size}", Modifier.weight(1f))
                    HighwayKpi("Agendamentos", "${vm.highwayAppointments.size}", Modifier.weight(1f))
                    HighwayKpi("Dia", "$day/${QuarterHour.DAYS_PER_MONTH}", Modifier.weight(1f))
                }
            }

            // 2. Seletor de dia D1..D30
            DaySelector(selected = day, onSelect = vm::selectHighwayDay)

            // 3. Paginação das docas (5 por página)
            DockPagination(
                page = vm.highwayPage,
                totalPages = vm.highwayTotalPages,
                pageSize = vm.highwayPageSize,
                totalLines = vm.highwayLines.size,
                onPage = vm::goToHighwayPage
            )

            if (vm.isLoading && vm.highwayLines.isEmpty()) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
            }

            // 4. Linhas com régua de 24h
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(vm.highwayPageLines, key = { it.code }) { line ->
                    GanttLineCard(
                        line = line,
                        day = day,
                        onAdd = { slot -> vm.clearMessages(); target = AppointmentTarget.New(line.code, day, slot) },
                        onTruckTap = { vm.clearMessages(); target = AppointmentTarget.Edit(it) }
                    )
                }
            }

            Text(
                "Toque em uma barra para editar/excluir, ou em um horário livre / botão + para agendar (RN021).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }

    target?.let { TruckAppointmentDialog(vm, it) { target = null } }
}

/** Exibe erros/sucessos do ViewModel em Snackbar (RN025 / RNF007). Suspenso enquanto um diálogo mostra o erro inline. */
@Composable
internal fun HighwayFeedbackHost(vm: MainViewModel, suppress: Boolean, content: @Composable () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val message = vm.errorMessage ?: vm.successMessage
    LaunchedEffect(message, suppress) {
        if (message != null && !suppress) {
            snackbar.showSnackbar(message)
            vm.clearMessages()
        }
    }
    Box(Modifier.fillMaxSize()) {
        content()
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun HighwayKpi(label: String, value: String, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(value, fontWeight = FontWeight.Bold, color = OceanPrimary, fontSize = 15.sp, maxLines = 1)
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), maxLines = 1)
        }
    }
}

@Composable
private fun DaySelector(selected: Int, onSelect: (Int) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(Unit) { state.scrollToItem((selected - 3).coerceAtLeast(0)) }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items((1..QuarterHour.DAYS_PER_MONTH).toList(), key = { it }) { d ->
            FilterChip(
                selected = d == selected,
                onClick = { onSelect(d) },
                label = { Text("D$d", maxLines = 1, softWrap = false) }
            )
        }
    }
}

@Composable
private fun DockPagination(page: Int, totalPages: Int, pageSize: Int, totalLines: Int, onPage: (Int) -> Unit) {
    val first = if (totalLines == 0) 0 else (page - 1) * pageSize + 1
    val last = minOf(page * pageSize, totalLines)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Exibindo Linhas %03d a %03d de $totalLines".format(first, last),
            style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = { onPage(page - 1) }, enabled = page > 1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Página anterior")
        }
        Text("Pág. $page/$totalPages", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = { onPage(page + 1) }, enabled = page < totalPages) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próxima página")
        }
    }
}

@Composable
private fun GanttLineCard(
    line: HighwayLine,
    day: Int,
    onAdd: (startSlot: Int) -> Unit,
    onTruckTap: (TruckSchedule) -> Unit
) {
    val trucks = remember(line.trucks, day) { line.trucksOn(day) }
    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(line.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${line.sectorName} • ${trucks.size} caminhões no Dia %02d".format(day),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Surface(shape = RoundedCornerShape(6.dp), color = TruckBarGreen.copy(alpha = 0.14f),
                    modifier = Modifier.widthIn(max = 150.dp)) {
                    Text(line.cargoProfile, color = TruckBarGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                }
                IconButton(onClick = { onAdd(trucks.firstFreeSlot(day)) }) {
                    Icon(Icons.Default.Add, "Agendar na ${line.code}", tint = OceanPrimary)
                }
            }
            GanttLineCanvas(trucks = trucks, day = day, onTruckTap = onTruckTap, onEmptyTap = onAdd,
                modifier = Modifier.padding(end = 6.dp))
        }
    }
}

/** Primeiro slot livre do dia a partir das 08:00 (sugestão para o botão +). */
private fun List<TruckSchedule>.firstFreeSlot(day: Int): Int {
    var slot = 32
    sortedBy { it.startOn(day) }.forEach { if (slot in it.startOn(day) until it.endOn(day)) slot = it.endOn(day) }
    return slot.coerceAtMost(QuarterHour.SLOTS_PER_DAY - 1)
}

/**
 * Régua de 24 h (96 slots de 15 min) com rolagem horizontal. Largura do slot derivada da tela
 * (≈12 h visíveis no celular) e convertida por density (RNF009). Toque, não arraste (RN021).
 */
@Composable
private fun GanttLineCanvas(
    trucks: List<TruckSchedule>,
    day: Int,
    onTruckTap: (TruckSchedule) -> Unit,
    onEmptyTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val slotDp = (maxWidth / 48).coerceIn(6.dp, 16.dp)
        val slotPx = with(density) { slotDp.toPx() }
        val scroll = rememberScrollState()
        val onSurface = MaterialTheme.colorScheme.onSurface
        val band = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        val axisPaint = remember(density, onSurface) {
            Paint().apply {
                isAntiAlias = true; textSize = with(density) { 9.sp.toPx() }
                color = onSurface.copy(alpha = 0.6f).toArgb(); typeface = Typeface.DEFAULT_BOLD
            }
        }
        val barPaint = remember(density) {
            TextPaint().apply { isAntiAlias = true; textSize = with(density) { 10.sp.toPx() }; color = android.graphics.Color.WHITE; typeface = Typeface.DEFAULT_BOLD }
        }
        val subPaint = remember(density) {
            TextPaint().apply { isAntiAlias = true; textSize = with(density) { 8.5.sp.toPx() }; color = android.graphics.Color.argb(225, 255, 255, 255) }
        }

        val tapTruck by rememberUpdatedState(onTruckTap)
        val tapEmpty by rememberUpdatedState(onEmptyTap)

        // Começa a régua próximo ao primeiro caminhão do dia.
        LaunchedEffect(trucks, day, slotPx) {
            val first = trucks.minOfOrNull { it.startOn(day) } ?: 28
            scroll.scrollTo(((first - 2).coerceAtLeast(0) * slotPx).toInt())
        }

        Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
            Canvas(
                Modifier
                    .width(slotDp * QuarterHour.SLOTS_PER_DAY)
                    .height(62.dp)
                    .pointerInput(trucks, day, slotPx) {
                        detectTapGestures { pos ->
                            val slot = (pos.x / slotPx).toInt().coerceIn(0, QuarterHour.SLOTS_PER_DAY - 1)
                            val hit = trucks.firstOrNull { slot in it.startOn(day) until it.endOn(day) }
                            if (hit != null) tapTruck(hit) else tapEmpty(slot)
                        }
                    }
            ) {
                val d = 1.dp.toPx()
                val axisH = 14 * d
                val top = axisH + 3 * d
                val bottom = size.height - 2 * d
                val native = drawContext.canvas.nativeCanvas

                drawRoundRect(band, Offset(0f, top), Size(size.width, bottom - top), CornerRadius(6 * d))

                for (slot in 0..QuarterHour.SLOTS_PER_DAY) {
                    val x = slot * slotPx
                    val isHour = slot % 4 == 0
                    val isMajor = slot % 16 == 0
                    if (!isHour && slotPx < 7 * d) continue
                    drawLine(
                        onSurface.copy(alpha = if (isMajor) 0.35f else if (isHour) 0.16f else 0.06f),
                        Offset(x, if (isMajor) axisH else top), Offset(x, bottom),
                        strokeWidth = if (isMajor) 1.2f * d else 0.6f * d
                    )
                    if (isMajor) {
                        val label = "%02dh".format(slot / 4)
                        axisPaint.textAlign = when (slot) {
                            0 -> Paint.Align.LEFT
                            QuarterHour.SLOTS_PER_DAY -> Paint.Align.RIGHT
                            else -> Paint.Align.CENTER
                        }
                        native.drawText(label, x + if (slot == 0) 2 * d else 0f, axisH - 3 * d, axisPaint)
                    }
                }

                trucks.forEach { t ->
                    val left = t.startOn(day) * slotPx + 1 * d
                    val width = ((t.endOn(day) - t.startOn(day)) * slotPx - 2 * d).coerceAtLeast(2 * d)
                    val barTop = top + 4 * d
                    val barH = bottom - top - 8 * d
                    drawRoundRect(TruckBarGreen, Offset(left, barTop), Size(width, barH), CornerRadius(6 * d))
                    val textW = width - 8 * d
                    if (textW > 18 * d) {
                        val title = TextUtils.ellipsize(t.label, barPaint, textW, TextUtils.TruncateAt.END).toString()
                        native.drawText(title, left + 4 * d, barTop + barH / 2f - 1 * d, barPaint)
                        val window = "${QuarterHour.format(t.startOn(day))} → ${QuarterHour.format(t.endOn(day))}"
                        val sub = TextUtils.ellipsize(window, subPaint, textW, TextUtils.TruncateAt.END).toString()
                        native.drawText(sub, left + 4 * d, barTop + barH / 2f + subPaint.textSize, subPaint)
                    }
                }
            }
        }
    }
}

// ============================================================================
// TruckAppointmentDialog (RF017 / RF022 / RN016-RN018 / RN021)
// ============================================================================
@Composable
internal fun TruckAppointmentDialog(vm: MainViewModel, target: AppointmentTarget, onDismiss: () -> Unit) {
    val editing = (target as? AppointmentTarget.Edit)?.schedule
    val newTarget = target as? AppointmentTarget.New
    val unloadOptions = remember(vm.highwayCargos) { vm.highwayCargos.filter { it.direction == HighwayDirection.UNLOAD } }
    val returnOptions = remember(vm.highwayCargos) { listOf<HighwayCargoItem?>(null) + vm.highwayCargos.filter { it.direction == HighwayDirection.RETURN } }

    var lineCode by remember { mutableStateOf(editing?.lineCode ?: newTarget?.lineCode ?: vm.highwayPageLines.firstOrNull()?.code ?: QuarterHour.lineCode(1)) }
    val historicalTruck = editing?.takeIf { schedule ->
        vm.registeredTrucks.none { it.plate.equals(schedule.plate, true) }
    }?.let { schedule ->
        RegisteredTruck(schedule.truckCode, schedule.plate, schedule.fleetNumber,
            schedule.carrierName, "Configuração do agendamento", schedule.pbtcTons)
    }
    val truckOptions = vm.registeredTrucks + listOfNotNull(historicalTruck)
    var truck by remember {
        mutableStateOf(truckOptions.firstOrNull { it.plate.equals(editing?.plate, true) } ?: truckOptions.firstOrNull())
    }
    var day by remember { mutableIntStateOf(editing?.dayNumber ?: newTarget?.day ?: vm.selectedHighwayDay) }
    var startSlot by remember { mutableIntStateOf(editing?.startSlot ?: newTarget?.startSlot ?: 32) }
    var unload by remember {
        mutableStateOf(unloadOptions.firstOrNull { it.name == (editing?.unloadCargo ?: truck?.defaultUnloadCargo) } ?: unloadOptions.firstOrNull())
    }
    var returnCargo by remember {
        mutableStateOf(returnOptions.firstOrNull { it?.name == (editing?.returnCargo ?: truck?.defaultReturnCargo) })
    }
    val dwell = (unload?.dwellSlots ?: 0) + (returnCargo?.dwellSlots ?: 0)
    // Ajuste manual sobre o dwell calculado (RN018); na edição preserva a duração gravada.
    var adjust by remember { mutableIntStateOf(editing?.let { it.durationSlots - dwell } ?: 0) }
    var confirmDelete by remember { mutableStateOf(false) }

    val endSlot = startSlot + (dwell + adjust).coerceAtLeast(1)
    val candidate = truck?.let { t ->
        TruckSchedule(
            id = editing?.id ?: 0L, lineCode = lineCode, truckCode = t.truckCode, plate = t.plate,
            fleetNumber = t.fleetNumber, dayNumber = day, startSlot = startSlot, endSlot = endSlot,
            unloadCargo = unload?.name.orEmpty(), returnCargo = returnCargo?.name.orEmpty(), pbtcTons = t.pbtcTons, carrierName = t.carrier
        )
    }
    val validation = when {
        truck == null -> "Cadastre um caminhão antes de agendar."
        unload == null -> "Selecione a carga de descarga."
        else -> vm.validateTruckSchedule(candidate!!)
    }

    AlertDialog(
        onDismissRequest = { if (!vm.isLoading) onDismiss() },
        title = { Text(if (editing == null) "Agendar Caminhão" else "Editar Agendamento #${editing.id}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (vm.highwayLine(lineCode) ?: vm.highwayLines.firstOrNull())?.let { selectedLine ->
                    PortSelect("Doca", selectedLine, vm.highwayLines, { it.displayName }) { lineCode = it.code }
                }
                truck?.let { selected ->
                    PortSelect("Caminhão", selected, truckOptions, { "${it.title} • ${it.carrier}" }) { t ->
                        truck = t
                        if (editing == null) {
                            unloadOptions.firstOrNull { it.name == t.defaultUnloadCargo }?.let { unload = it }
                            returnCargo = returnOptions.firstOrNull { it?.name == t.defaultReturnCargo }
                        }
                    }
                }
                Stepper("Dia do mês", "%02d".format(day),
                    onMinus = { day = (day - 1).coerceAtLeast(1) }, onPlus = { day = (day + 1).coerceAtMost(QuarterHour.DAYS_PER_MONTH) })
                PortSelect("Slot inicial", startSlot, (0 until QuarterHour.SLOTS_PER_DAY).toList(),
                    { "${QuarterHour.format(it)} (slot $it)" }) { startSlot = it }
                unload?.let { u ->
                    PortSelect("↓ Descarga", u, unloadOptions, { "${it.name} • ${it.dwellSlots} slots" }) { unload = it }
                }
                PortSelect("↑ Retorno", returnCargo, returnOptions, { it?.let { c -> "${c.name} • ${c.dwellSlots} slots" } ?: "Sem retorno (vazio)" }) {
                    returnCargo = it
                }
                Stepper("Slot final", QuarterHour.format(endSlot.coerceAtMost(QuarterHour.SLOTS_PER_DAY)),
                    onMinus = { if (dwell + adjust > 1) adjust-- }, onPlus = { adjust++ })
                Text(
                    "Dwell time: $dwell slots (${QuarterHour.duration(dwell)})" +
                        (if (adjust != 0) " • ajuste ${if (adjust > 0) "+" else ""}${adjust * 15} min" else "") +
                        "\nJanela: ${candidate?.takeIf { it.validateShape() == null }?.windowLabel ?: "fora dos limites do mês"}",
                    style = MaterialTheme.typography.bodySmall
                )
                val message = validation ?: vm.errorMessage
                if (message != null) {
                    Surface(color = DangerZoneRed.copy(alpha = 0.12f), shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DangerZoneRed.copy(alpha = 0.5f))) {
                        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Warning, null, tint = DangerZoneRed, modifier = Modifier.size(16.dp))
                            Text(message, color = DangerZoneRed, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { candidate?.let { vm.addOrUpdateTruck(it, onDismiss) } },
                enabled = validation == null && !vm.isLoading) { Text("Salvar") }
        },
        dismissButton = {
            Row {
                if (editing != null) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !vm.isLoading) {
                        Text("Excluir", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss, enabled = !vm.isLoading) { Text("Cancelar") }
            }
        }
    )

    if (confirmDelete && editing != null) {
        ConfirmDeleteDialog("${editing.label} — ${editing.windowLabel}", vm.isLoading, { confirmDelete = false }) {
            confirmDelete = false
            vm.deleteTruck(editing.id, onDismiss)
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onMinus, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("−") }
        Text(value, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp))
        OutlinedButton(onClick = onPlus, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("+") }
    }
}
