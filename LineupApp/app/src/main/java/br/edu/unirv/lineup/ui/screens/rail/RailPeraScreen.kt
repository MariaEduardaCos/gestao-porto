package br.edu.unirv.lineup.ui.screens.rail

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.unirv.lineup.data.model.RailTerminalBranch
import br.edu.unirv.lineup.data.model.TrainArrivalRecord
import br.edu.unirv.lineup.ui.theme.DangerZoneRed
import br.edu.unirv.lineup.ui.theme.HighTideGreen
import br.edu.unirv.lineup.ui.theme.OceanDarkBackground
import br.edu.unirv.lineup.ui.theme.OceanPrimary
import br.edu.unirv.lineup.ui.theme.ScheduledOrange
import br.edu.unirv.lineup.ui.viewmodel.MainViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val MutedText: Color @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
private val PanelColor: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
private val OutlineSoft: Color @Composable get() = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

private fun axisColor(train: TrainArrivalRecord): Color =
    if (train.trunkAxis.contains("MRS", ignoreCase = true)) ScheduledOrange else OceanPrimary

private fun hourWindow(train: TrainArrivalRecord) =
    train.formattedWindow()

@Composable
fun RailPeraScreen(vm: MainViewModel) {
    val selectedDate = vm.selectedPeraDate
    val selectedHour = vm.selectedPeraHour
    val arrivals = vm.peraDailySchedule.filter { it.date == selectedDate }
    val branches = vm.railBranches
    var vertical by rememberSaveable { mutableStateOf(true) }

    // Sincronização reativa com a hora do Slider (RF010 / RN011)
    val activeTrain = remember(vm.peraActiveTrains, arrivals, selectedHour, selectedDate) {
        vm.peraActiveTrains.firstOrNull { it.date == selectedDate && it.isOccupyingAt(selectedHour) }
            ?: arrivals.firstOrNull { it.isOccupyingAt(selectedHour) }
    }
    val approachingTrain = remember(arrivals, selectedHour) {
        arrivals.firstOrNull { it.isApproachingAt(selectedHour) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    ) {
        item { HourQueryCard(vm, selectedDate, selectedHour, activeTrain, branches) }
        item {
            PeraCard(
                selectedDate = selectedDate,
                selectedHour = selectedHour,
                activeTrain = activeTrain,
                approachingTrain = approachingTrain,
                branches = branches,
                blockedAxes = vm.railAxesYards.filter { !it.isActive }.map { it.code },
                vertical = vertical,
                onOrientation = { vertical = it }
            )
        }
        item { ScheduleCard(arrivals, selectedHour) }
        item { BranchesCard(branches) { code, active -> vm.toggleRailBranchAmv(code, active) } }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
}

// ---------------------------------------------------------------------------
// 1. Consulta hora a hora (Slider + -1h/+1h + destaque + KPIs)
// ---------------------------------------------------------------------------
@Composable
private fun HourQueryCard(
    vm: MainViewModel,
    selectedDate: String,
    selectedHour: Int,
    activeTrain: TrainArrivalRecord?,
    branches: List<RailTerminalBranch>
) = SectionCard {
    var dateInput by remember(selectedDate) { mutableStateOf(selectedDate) }
    Text(
        "Gestão de Terminais Ferroviários & Pera Ferroviária — Malha FIPS",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )
    Text(
        "Inspeção hora a hora da ocupação da Pera Ferroviária (Loop de Outeirinhos)",
        style = MaterialTheme.typography.bodySmall,
        color = MutedText
    )

    Surface(shape = RoundedCornerShape(12.dp), color = PanelColor, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = dateInput,
                    onValueChange = { dateInput = it },
                    label = { Text("Data (dd/MM/aaaa)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { vm.clearMessages(); vm.selectPeraDate(dateInput) }) { Text("Consultar") }
            }
            vm.errorMessage?.let { Text(it, color = DangerZoneRed, style = MaterialTheme.typography.bodySmall) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("🕒 CONSULTA HORA A HORA", style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold, color = MutedText, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, OutlineSoft)
                ) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.DateRange, null, tint = DangerZoneRed, modifier = Modifier.size(14.dp))
                        Text(selectedDate, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { vm.selectPeraHour(selectedHour - 1) }, enabled = selectedHour > 0,
                    shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("◄ -1h", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Surface(shape = RoundedCornerShape(10.dp), color = OceanPrimary, modifier = Modifier.weight(1f)) {
                    Text("%02d:00".format(selectedHour), color = Color.White, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(vertical = 9.dp).wrapContentWidth(Alignment.CenterHorizontally))
                }
                FilledTonalButton(onClick = { vm.selectPeraHour(selectedHour + 1) }, enabled = selectedHour < 23,
                    shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
                    Text("+1h ►", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Column {
                Slider(
                    value = selectedHour.toFloat(),
                    onValueChange = { vm.selectPeraHour(it.roundToInt()) },
                    valueRange = 0f..23f,
                    steps = 22,
                    colors = SliderDefaults.colors(thumbColor = OceanPrimary, activeTrackColor = OceanPrimary)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(0, 3, 6, 9, 12, 15, 18, 21, 23).forEach { h ->
                        val sel = h == selectedHour
                        Text("${h}h", fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            color = if (sel) OceanPrimary else MutedText)
                    }
                }
            }
        }
    }

    // Card de destaque da hora (trem descarregando ou via livre)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (activeTrain != null) OceanPrimary.copy(alpha = 0.10f) else HighTideGreen.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, (if (activeTrain != null) OceanPrimary else HighTideGreen).copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🚆", fontSize = 14.sp)
            Text(
                text = activeTrain?.let {
                    "${it.prefix} (${it.cargoProduct}) • ${it.date} • ${it.formattedWindow()} • " +
                        "Descarregando nas Moegas em Movimento Contínuo • ${it.wagonCount} vagões (${it.lengthKm} km / ${it.totalTonnage} t)"
                } ?: "Via livre às %02d:00 — Anel da Pera desocupado, aguardando a próxima janela operacional.".format(selectedHour),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (activeTrain != null) OceanPrimary else HighTideGreen
            )
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KpiTile("Malha Interna FIPS", "+100 km de trilhos", OceanPrimary, Modifier.weight(1f))
        val active = branches.count { it.amvActive }
        KpiTile("Mudança de Via (AMVs)", "126 AMVs instalados", OceanPrimary, Modifier.weight(1f),
            footer = "$active/${branches.size} chaves ativas")
    }
}

@Composable
private fun KpiTile(label: String, value: String, color: Color, modifier: Modifier, footer: String? = null) {
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, OutlineSoft), modifier = modifier) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 11.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            footer?.let { Text(it, fontSize = 10.sp, color = MutedText) }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. Diagrama da Pera (Canvas) com orientação Vertical/Horizontal
// ---------------------------------------------------------------------------
@Composable
private fun PeraCard(
    selectedDate: String,
    selectedHour: Int,
    activeTrain: TrainArrivalRecord?,
    approachingTrain: TrainArrivalRecord?,
    branches: List<RailTerminalBranch>,
    blockedAxes: List<String>,
    vertical: Boolean,
    onOrientation: (Boolean) -> Unit
) = SectionCard {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("PERA FERROVIÁRIA", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f))
        Row(
            Modifier
                .border(1.dp, OutlineSoft, RoundedCornerShape(8.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            OrientationChip("↕ 90° Vertical", vertical) { onOrientation(true) }
            OrientationChip("↔ Horizontal", !vertical) { onOrientation(false) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendDot(HighTideGreen, "Trem Cheio (Carregado)", filled = true)
        LegendDot(OceanPrimary, "Vagões Vazios", filled = false)
        LegendDot(HighTideGreen, "AMVs / Desvios", filled = true)
    }
    Surface(shape = RoundedCornerShape(12.dp), color = PanelColor, modifier = Modifier.fillMaxWidth()) {
        PeraTopologyCanvas(selectedDate, selectedHour, activeTrain, approachingTrain, branches, vertical, blockedAxes)
    }
}

@Composable
private fun OrientationChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) OceanDarkBackground else Color.Transparent,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            color = if (selected) Color.White else MutedText,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
    }
}

@Composable
private fun LegendDot(color: Color, label: String, filled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier
                .size(8.dp)
                .then(if (filled) Modifier.background(color, CircleShape) else Modifier.border(1.5.dp, color, CircleShape))
        )
        Text(label, fontSize = 10.sp, color = MutedText, maxLines = 1, softWrap = false)
    }
}

// ---------------------------------------------------------------------------
// 3. Cronograma horário de trens
// ---------------------------------------------------------------------------
@Composable
private fun ScheduleCard(arrivals: List<TrainArrivalRecord>, selectedHour: Int) = SectionCard {
    SectionTitle("CRONOGRAMA HORÁRIO DE TRENS (CHEGADA & OCUPAÇÃO DA PERA)")
    if (arrivals.isEmpty()) {
        Text("Nenhuma composição programada.", style = MaterialTheme.typography.bodySmall, color = MutedText)
    }
    arrivals.forEach { train ->
        val isOccupying = train.isOccupyingAt(selectedHour)
        val done = selectedHour >= train.endHour
        val approaching = train.isApproachingAt(selectedHour)
        // RF010: texto específico do cronograma da Pera
        val statusText = when {
            done -> "Ciclo Concluído • Retornou Vazio ao Interior"
            isOccupying -> "Descarregando nas moegas (Ocupando a Pera)"
            approaching -> "Em Aproximação (Descendo a Serra)"
            else -> "Programada"
        }
        val statusColor = when {
            done -> HighTideGreen
            isOccupying -> OceanPrimary
            approaching -> ScheduledOrange
            else -> MutedText
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isOccupying) OceanPrimary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(if (isOccupying) 1.5.dp else 1.dp, if (isOccupying) OceanPrimary else OutlineSoft),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).background(axisColor(train), CircleShape))
                    Text("${train.prefix} • ${train.cargoProduct}", style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isOccupying) OceanPrimary else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(if (isOccupying) "OCUPANDO AGORA" else train.formattedWindow(),
                            fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                            color = if (isOccupying) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                Text("📅 ${train.date}    🕒 ${train.formattedWindow()}", fontSize = 11.sp, color = MutedText)
                Text("🚃 ${train.wagonCount} vagões (${train.totalTonnage} t) • ${train.trunkAxis} → ${train.destinationHopper}",
                    fontSize = 11.sp, color = MutedText)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (done) Icons.Default.CheckCircle else Icons.Default.Info, null,
                        tint = statusColor, modifier = Modifier.size(13.dp))
                    Text("Às %02d:00: $statusText".format(selectedHour), fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold, color = statusColor)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. Ramais, moegas e chaves AMV (sincronizado com RailBranchesScreen - RN015)
// ---------------------------------------------------------------------------
@Composable
private fun BranchesCard(branches: List<RailTerminalBranch>, onToggle: (String, Boolean) -> Unit) = SectionCard {
    SectionTitle("RAMAIS, MOEGAS SUBTERRÂNEAS & CHAVES AMV (OUTEIRINHOS / FIPS)")
    branches.forEach { branch ->
        val color = if (branch.amvActive) HighTideGreen else DangerZoneRed
        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, OutlineSoft), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = branch.amvActive, onCheckedChange = { onToggle(branch.code, it) },
                    colors = CheckboxDefaults.colors(checkedColor = OceanDarkBackground))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${branch.code} (${branch.amvCode}) — ${branch.name}", style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(branch.location, fontSize = 11.sp, color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Carga: ${branch.cargoType} • ${branch.dailyCapacityWagons} vagões/dia", fontSize = 11.sp,
                        color = MutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.14f),
                    modifier = Modifier.padding(start = 6.dp)) {
                    Text(if (branch.amvActive) "AMV Ativo" else "AMV Inativo", fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Canvas topológico. Coordenadas em dp convertidas por density; o anel é percorrido
// em sentido anti-horário na tela (ângulo decrescente, já que o eixo Y aponta para baixo).
// ---------------------------------------------------------------------------
@Composable
private fun PeraTopologyCanvas(
    selectedDate: String,
    selectedHour: Int,
    activeTrain: TrainArrivalRecord?,
    approachingTrain: TrainArrivalRecord?,
    branches: List<RailTerminalBranch>,
    vertical: Boolean,
    blockedAxes: List<String>
) {
    var inspected by remember { mutableStateOf<RailTerminalBranch?>(null) }
    val hitAreas = remember { mutableMapOf<String, Rect>() }
    val density = LocalDensity.current
    val textColor = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val ringColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    val bold = remember(density) {
        Paint().apply { isAntiAlias = true; typeface = Typeface.DEFAULT_BOLD; textSize = with(density) { 10.sp.toPx() } }
    }
    val small = remember(density) {
        Paint().apply { isAntiAlias = true; textSize = with(density) { 8.5.sp.toPx() } }
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(if (vertical) 480.dp else 330.dp)
            .pointerInput(branches, vertical) {
                detectTapGestures { point ->
                    val code = hitAreas.entries.firstOrNull { it.value.contains(point) }?.key
                    inspected = branches.firstOrNull { it.code == code }
                }
            }
    ) {
        val d = 1.dp.toPx()
        val w = size.width
        val h = size.height
        val native = drawContext.canvas.nativeCanvas

        fun text(t: String, x: Float, y: Float, p: Paint, c: Color, align: Paint.Align = Paint.Align.CENTER) {
            p.color = c.toArgb(); p.textAlign = align; native.drawText(t, x, y, p)
        }
        fun pill(t: String, cx: Float, cy: Float, bg: Color, fg: Color, border: Color? = null, p: Paint = bold) {
            val tw = p.measureText(t) + 14 * d
            val left = (cx - tw / 2f).coerceIn(2 * d, (w - tw - 2 * d).coerceAtLeast(2 * d))
            val top = cy - 10 * d
            drawRoundRect(bg, Offset(left, top), Size(tw, 20 * d), CornerRadius(6 * d))
            if (border != null) drawRoundRect(border, Offset(left, top), Size(tw, 20 * d), CornerRadius(6 * d), style = Stroke(1.5f * d))
            text(t, left + tw / 2f, cy + p.textSize * 0.35f, p, fg)
        }

        // Geometria por orientação
        val triagem: Offset
        val mrsStart: Offset
        val rumoStart: Offset
        val center: Offset
        val r: Float
        val front: Float // ângulo (graus) do ponto do anel voltado para a triagem
        if (vertical) {
            mrsStart = Offset(w * 0.12f, 62 * d)
            rumoStart = Offset(w * 0.88f, 62 * d)
            triagem = Offset(w / 2f, 140 * d)
            r = minOf(w * 0.33f, 120 * d)
            center = Offset(w / 2f, 186 * d + r)
            front = 270f
        } else {
            mrsStart = Offset(10 * d, 70 * d)
            rumoStart = Offset(10 * d, h - 24 * d)
            triagem = Offset(w * 0.24f, h / 2f + 22 * d)
            r = minOf(w * 0.20f, h / 2f - 70 * d)
            center = Offset(triagem.x + 40 * d + r, h / 2f + 22 * d)
            front = 180f
        }
        val entryA = front - 15f
        val exitA = front + 15f
        fun onRing(aDeg: Float, extra: Float = 0f): Offset {
            val rad = aDeg * PI / 180.0
            return Offset(center.x + ((r + extra) * cos(rad)).toFloat(), center.y + ((r + extra) * sin(rad)).toFloat())
        }

        // Pílula do cenário
        pill("🕒 Cenário: $selectedDate às %02d:00".format(selectedHour), w / 2f, 18 * d, OceanDarkBackground, Color.White)

        // Interdição refletida no próprio diagrama.
        val mrsBlocked = blockedAxes.any { it.contains("MRS") }
        val rumoBlocked = blockedAxes.any { it.contains("RUMO") }
        drawLine(if (mrsBlocked) DangerZoneRed else ScheduledOrange, mrsStart, triagem, 4 * d)
        drawLine(if (rumoBlocked) DangerZoneRed else OceanPrimary, rumoStart, triagem, 4 * d)
        if (blockedAxes.isNotEmpty()) pill("INTERDITADO: ${blockedAxes.joinToString()}", w/2f, 92*d, DangerZoneRed, Color.White, p = small)
        if (vertical) {
            text("▲ Eixo 1: MRS", 8 * d, 44 * d, bold, ScheduledOrange, Paint.Align.LEFT)
            text("Cremalheira Paranapiacaba", 8 * d, 56 * d, small, textColor.copy(alpha = 0.6f), Paint.Align.LEFT)
            text("Eixo 2: Rumo ▲", w - 8 * d, 44 * d, bold, OceanPrimary, Paint.Align.RIGHT)
            text("Mairinque-Santos", w - 8 * d, 56 * d, small, textColor.copy(alpha = 0.6f), Paint.Align.RIGHT)
        } else {
            text("▶ Eixo 1: MRS", 8 * d, 62 * d, bold, ScheduledOrange, Paint.Align.LEFT)
            text("▶ Eixo 2: Rumo", 8 * d, h - 32 * d, bold, OceanPrimary, Paint.Align.LEFT)
        }

        // Pescoço: entrada cheia (verde) e saída vazia (azul tracejado)
        drawLine(HighTideGreen, triagem, onRing(entryA), 3.5f * d)
        drawLine(OceanPrimary, onRing(exitA), triagem, 3f * d,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * d, 4 * d)))

        // Anel
        drawCircle(ringColor, r, center, style = Stroke(6 * d))

        // Composição ativa: trecho percorrido destacado + posição atual
        var trainPos: Offset? = null
        var loaded = true
        if (activeTrain != null) {
            val span = (activeTrain.endMinutes - activeTrain.startMinutes).coerceAtLeast(1)
            val progress = ((selectedHour*60 - activeTrain.startMinutes + 30f) / span).coerceIn(0.04f, 0.96f)
            val travelled = progress * 330f
            loaded = progress < 0.55f
            drawArc(
                color = if (loaded) HighTideGreen else OceanPrimary,
                startAngle = entryA - travelled, sweepAngle = travelled, useCenter = false,
                topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r),
                style = Stroke(6 * d)
            )
            trainPos = onRing(entryA - travelled)
        }

        // Setas anti-horárias (RN009)
        listOf(40f, 120f, 200f, 280f).forEach { k ->
            val a = entryA - k
            val p = onRing(a)
            val rad = a * PI / 180.0
            val tx = sin(rad).toFloat(); val ty = -cos(rad).toFloat()
            val s = 6 * d
            drawPath(Path().apply {
                moveTo(p.x + tx * s, p.y + ty * s)
                lineTo(p.x - tx * s - ty * s * 0.8f, p.y - ty * s + tx * s * 0.8f)
                lineTo(p.x - tx * s + ty * s * 0.8f, p.y - ty * s - tx * s * 0.8f)
                close()
            }, HighTideGreen)
        }

        // Ramais / moegas com chaves AMV ao redor do anel
        val ramais = branches.take(7)
        hitAreas.clear()
        ramais.forEachIndexed { i, b ->
            val a = entryA - 30f - i * (300f / (ramais.size-1).coerceAtLeast(1))
            val node = onRing(a)
            val out = onRing(a, if (vertical) 30 * d else 26 * d)
            val c = if (b.amvActive) HighTideGreen else DangerZoneRed
            drawLine(c, node, out, 2 * d)
            drawCircle(c, 4.5f * d, node)
            drawCircle(surface, 2f * d, node)
            val label = "${b.code} • ${b.cargoType.split(' ', '/', '(').first()}"
            pill(label, out.x, out.y, surface, c, border = c, p = small)
            val tw = small.measureText(label) + 14*d
            val left = (out.x-tw/2).coerceIn(2*d,(w-tw-2*d).coerceAtLeast(2*d))
            hitAreas[b.code] = Rect(minOf(left,node.x-15*d),minOf(out.y-15*d,node.y-15*d),maxOf(left+tw,node.x+15*d),maxOf(out.y+15*d,node.y+15*d))
        }

        // Nó FIPS TRIAGEM
        pill("FIPS TRIAGEM", triagem.x, triagem.y, OceanDarkBackground, Color.White)

        // Texto central
        text("PERA FERROVIÁRIA", center.x, center.y - 8 * d, bold, textColor)
        text("DE SANTOS", center.x, center.y + 5 * d, bold, textColor)
        text("Moegas Subterrâneas", center.x, center.y + 18 * d, small, textColor.copy(alpha = 0.6f))

        // Trem ativo (badge escuro) ou trem descendo a serra
        if (activeTrain != null && trainPos != null) {
            val c = if (loaded) HighTideGreen else OceanPrimary
            drawCircle(c.copy(alpha = 0.3f), 12 * d, trainPos)
            drawCircle(c, 6.5f * d, trainPos)
            drawCircle(Color.White, 2.5f * d, trainPos)
            val badge = "${activeTrain.prefix} (${if (loaded) "CHEIO" else "VAZIO"} • ${hourWindow(activeTrain)})"
            // Selo fixo (sob a pílula do cenário / acima do anel) para não cobrir os ramais
            val badgeCenter = if (vertical) Offset(w / 2f, triagem.y + 26 * d) else Offset(w / 2f, 42 * d)
            pill(badge, badgeCenter.x, badgeCenter.y, OceanDarkBackground, Color.White, border = c, p = small)
        } else if (approachingTrain != null) {
            val start = if (approachingTrain.trunkAxis.contains("MRS", ignoreCase = true)) mrsStart else rumoStart
            val mid = Offset((start.x + triagem.x) / 2f, (start.y + triagem.y) / 2f)
            drawCircle(ScheduledOrange, 6.5f * d, mid)
            drawCircle(Color.White, 2.5f * d, mid)
            pill("${approachingTrain.prefix} (Descendo a Serra)", mid.x, mid.y - 18 * d, OceanDarkBackground, Color.White, p = small)
        }
    }
    inspected?.let { b ->
        AlertDialog(onDismissRequest = { inspected = null }, title = { Text(b.code) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(b.name); Text(b.location); Text(b.cargoType)
                Text("Capacidade nominal: ${b.dailyCapacityWagons} vagões/dia")
                Text(if (b.amvActive) "AMV ABERTA / Ativo" else "AMV BYPASS / Inativo")
            } }, confirmButton = { TextButton(onClick = { inspected = null }) { Text("Fechar") } })
    }

}
