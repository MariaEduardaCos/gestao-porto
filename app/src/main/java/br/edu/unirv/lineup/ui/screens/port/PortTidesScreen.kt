package br.edu.unirv.lineup.ui.screens.port

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.edu.unirv.lineup.data.model.TideMeasurement
import br.edu.unirv.lineup.data.model.TideTable
import br.edu.unirv.lineup.ui.components.*
import br.edu.unirv.lineup.ui.theme.DangerZoneRed
import br.edu.unirv.lineup.ui.theme.HighTideGreen
import br.edu.unirv.lineup.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PortTidesScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<TideTable?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TideTable?>(null) }
    var inspectingDay by remember { mutableStateOf<TideRow.Day?>(null) }
    val active = vm.activeTideTable

    val rows = buildList<TideRow> {
        vm.tideTables.forEach { table ->
            val matchesMonth = matchesPortSearch(query, table.monthLabel, table.sourceFileName)
            val days = if (table.id == active?.id) {
                table.measurements.groupBy { it.dayNumber }.mapNotNull { (day, readings) ->
                    val blocked = table.isLowTide(day)
                    if (matchesMonth || matchesPortSearch(query, dayLabel(day), statusLabel(blocked))) {
                        TideRow.Day(day, table.monthLabel, blocked, readings)
                    } else null
                }
            } else emptyList()
            if (matchesMonth || days.isNotEmpty()) {
                add(TideRow.Month(table))
                addAll(days)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Seletor horizontal responsivo de tábuas mensais (Corrige quebra vertical do botão na Figura 11)
        if (vm.tideTables.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(vm.tideTables, key = { it.id }) { table ->
                    val selected = table.id == active?.id
                    FilterChip(
                        selected = selected,
                        onClick = { if (!selected) vm.switchTideTable(table.id) },
                        label = {
                            Text(
                                text = table.monthLabel,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Visible,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }
        }

        PortList(
            title = "Tábua de Marés do Porto de Santos",
            query = query,
            onQuery = { query = it },
            searchLabel = "Buscar mês, dia ou status",
            rows = rows,
            key = TideRow::key,
            busy = vm.isLoading,
            feedback = vm.errorMessage ?: vm.successMessage,
            onNew = {
                vm.clearMessages()
                editing = null
                showEditor = true
            }
        ) { row ->
            when (row) {
                is TideRow.Month -> {
                    val table = row.table
                    PortCard(
                        name = table.monthLabel,
                        details = listOf("${table.totalMeasurements} medições · intervalos de 30 min"),
                        badge = if (table.activeMonth) "Tábua Ativa" else "Clique no chip acima para ativar",
                        badgeColor = if (table.activeMonth) HighTideGreen else MaterialTheme.colorScheme.primary,
                        onEdit = {
                            vm.clearMessages()
                            editing = table
                            showEditor = true
                        },
                        onDelete = { vm.clearMessages(); deleting = table }
                    )
                }
                is TideRow.Day -> {
                    val color = if (row.blocked) DangerZoneRed else HighTideGreen
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { inspectingDay = row },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${dayLabel(row.day)} de ${row.monthLabel}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (row.blocked) DangerZoneRed else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Altura: %.2fm a %.2fm (%d medições de 30 min)".format(
                                        row.readings.minOf { it.heightMeters },
                                        row.readings.maxOf { it.heightMeters },
                                        row.readings.size
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                                )
                            }

                            // Pill horizontal legível e clicável (Corrige badge vertical espremido da Figura 11)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = color.copy(alpha = 0.18f),
                                onClick = { inspectingDay = row }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (row.blocked) Icons.Default.Close else Icons.Default.Check,
                                        contentDescription = null,
                                        tint = color,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (row.blocked) "MARÉ BAIXA" else "MARÉ ALTA",
                                        color = color,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    inspectingDay?.let { dayRow ->
        AlertDialog(
            onDismissRequest = { inspectingDay = null },
            title = {
                Text(
                    text = "${dayLabel(dayRow.day)} · ${statusLabel(dayRow.blocked)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (dayRow.blocked)
                            "RN002: Atracação e manobras de grande calado bloqueadas neste dia."
                        else
                            "Navegação e atracação liberadas conforme tábua astronômica.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (dayRow.blocked) DangerZoneRed else HighTideGreen
                    )
                    Text(
                        text = "Leituras de 30 em 30 min (amostra):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    dayRow.readings.chunked(6).map { it.first() }.forEach { m ->
                        Text(
                            text = "• ${m.timeStr} → ${"%.2f".format(m.heightMeters)} m (${if (m.highTide) "Alta" else "Baixa"})",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingDay = null }) { Text("Fechar") }
            }
        )
    }

    if (showEditor) TideEditor(vm, editing) { showEditor = false }
    deleting?.let { table ->
        ConfirmDeleteDialog(table.monthLabel, vm.isLoading, { deleting = null }) {
            deleting = null
            vm.deleteTide(table.id) {}
        }
    }
}

private sealed class TideRow(val key: String) {
    data class Month(val table: TideTable) : TideRow("month-${table.id}")
    data class Day(
        val day: Int,
        val monthLabel: String,
        val blocked: Boolean,
        val readings: List<TideMeasurement>
    ) : TideRow("day-$day")
}

private fun dayLabel(day: Int) = "Dia %02d".format(day)
private fun statusLabel(blocked: Boolean) =
    if (blocked) "Maré Baixa (Bloqueado)" else "Maré Alta (Liberado)"

@Composable
private fun TideEditor(vm: MainViewModel, table: TideTable?, close: () -> Unit) {
    var label by remember { mutableStateOf(table?.monthLabel.orEmpty()) }
    var csv by remember { mutableStateOf<String?>(null) }
    var source by remember { mutableStateOf(table?.sourceFileName?.substringAfterLast('/').orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            reading = true
            error = null
            scope.launch {
                try {
                    val (file, content) = withContext(Dispatchers.IO) {
                        val file = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "mare.csv"
                        val content = resolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                            val buffer = CharArray(262_144)
                            var size = 0
                            while (size < buffer.size) {
                                val count = reader.read(buffer, size, buffer.size - size)
                                if (count < 0) break
                                size += count
                            }
                            require(size < buffer.size) { "O arquivo CSV é grande demais." }
                            String(buffer, 0, size)
                        } ?: error("Não foi possível abrir o CSV.")
                        file to content
                    }
                    source = file
                    csv = content
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    error = e.localizedMessage
                } finally {
                    reading = false
                }
            }
        }
    }
    PortEditor(
        title = if (table == null) "Nova tábua de marés" else "Editar tábua de marés",
        busy = vm.isLoading || reading,
        allowed = label.isNotBlank() && (csv != null || table?.measurements?.isNotEmpty() == true),
        error = error ?: vm.errorMessage,
        onDismiss = close,
        onSave = {
            val data = csv ?: checkNotNull(table).measurements.joinToString("\n") { readingItem ->
                val status = if (readingItem.highTide) "ALTA" else "BAIXA"
                "${readingItem.dayNumber};${readingItem.timeStr};${readingItem.heightMeters};$status"
            }
            vm.saveTide(label.trim(), source, data, table, close)
        }
    ) {
        PortField(label, { label = it }, "Mês de referência")
        OutlinedButton(onClick = { picker.launch("*/*") }, enabled = !reading && !vm.isLoading) {
            Text("Selecionar CSV")
        }
        if (source.isNotBlank()) Text(source)
        Text("Informe as 48 leituras de cada dia, em intervalos de 30 minutos.")
    }
}
