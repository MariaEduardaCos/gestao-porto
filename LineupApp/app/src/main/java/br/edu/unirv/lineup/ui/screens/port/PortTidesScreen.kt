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
    var day by rememberSaveable { mutableIntStateOf(1) }
    var time by rememberSaveable { mutableStateOf("") }
    var high by remember { mutableStateOf(true) }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TideTable?>(null) }
    var deleting by remember { mutableStateOf<TideTable?>(null) }
    val active = vm.activeTideTable
    val readings = active?.measurements.orEmpty()
    LaunchedEffect(active?.id, day, active?.lowTideDays) { high = active?.isLowTide(day) != true }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(vm.tideTables, key = { it.id }) { table ->
                FilterChip(selected = table.id == active?.id, onClick = { vm.switchTideTable(table.id) }, label = { Text(table.monthLabel) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Medições" to readings.size.toString(), "Mínima" to "%.2fm".format(readings.minOfOrNull { it.heightMeters } ?: 0.0),
                "Máxima" to "%.2fm".format(readings.maxOfOrNull { it.heightMeters } ?: 0.0), "Dias críticos" to (active?.lowTideDays?.size ?: 0).toString()).forEach { (label,value) ->
                ElevatedCard(Modifier.weight(1f)) { Column(Modifier.padding(5.dp)) { Text(label, style = MaterialTheme.typography.labelSmall); Text(value, style = MaterialTheme.typography.titleSmall) } }
            }
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            if (readings.isNotEmpty()) {
                val max = (readings.maxOf { it.heightMeters } + 0.2).toFloat().coerceAtLeast(1f)
                active?.lowTideDays?.forEach { d -> drawRect(Color.Red.copy(alpha = 0.12f), androidx.compose.ui.geometry.Offset((d-1)*size.width/30, 0f), androidx.compose.ui.geometry.Size(size.width/30,size.height)) }
                val path = androidx.compose.ui.graphics.Path()
                readings.forEachIndexed { i,m ->
                    val x = i.toFloat() / (readings.size-1).coerceAtLeast(1) * size.width
                    val y = size.height - m.heightMeters.toFloat()/max*size.height
                    if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                drawPath(path, Color(0xFF0284C7), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
        }
        Text("Mês completo: dias 01 a 30 • faixas vermelhas = BAIXA (≤ 0,4m)", style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PortSelect("Dia", day, (1..30).toList(), { "Dia %02d".format(it) }) { day = it } }
            OutlinedTextField(time, { time = it }, label = { Text("Horário (08:30)") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PortSelect("Condição do dia", high, listOf(true,false), { if (it) "ALTA - Liberado" else "BAIXA - Bloqueado" }) { high = it } }
            Button(onClick = { vm.updateTideDay(day, high) }, enabled = !vm.isLoading && active != null) { Text("Aplicar") }
        }
        vm.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        vm.successMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
        Text("${readings.count { it.dayNumber == day && (time.isBlank() || it.timeStr.contains(time)) }} leituras filtradas • 48 por dia", style = MaterialTheme.typography.labelSmall)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f)) {
            items(readings.filter { it.dayNumber == day && (time.isBlank() || it.timeStr.contains(time)) }, key = { "${it.dayNumber}-${it.timeStr}" }) { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Dia %02d • %s".format(m.dayNumber,m.timeStr))
                    Text("%.2f m".format(m.heightMeters))
                    Text(if (m.highTide) "ALTA" else "BAIXA", color = if (m.highTide) HighTideGreen else DangerZoneRed)
                }
                HorizontalDivider()
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { editing = active; showEditor = true }, enabled = active != null) { Text("Editar tábua") }
            TextButton(onClick = { deleting = active }, enabled = active != null) { Text("Excluir") }
            OutlinedButton(onClick = { editing = null; showEditor = true }) { Text("Importar CSV") }
        }
    }
    if (showEditor) TideEditor(vm, editing) { showEditor = false }
    deleting?.let { table -> ConfirmDeleteDialog(table.monthLabel, vm.isLoading, { deleting = null }) { deleting = null; vm.deleteTide(table.id) {} } }
}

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
