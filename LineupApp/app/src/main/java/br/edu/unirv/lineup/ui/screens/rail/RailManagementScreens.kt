package br.edu.unirv.lineup.ui.screens.rail

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.unirv.lineup.data.model.*
import br.edu.unirv.lineup.ui.components.*
import br.edu.unirv.lineup.ui.theme.DangerZoneRed
import br.edu.unirv.lineup.ui.theme.HighTideGreen
import br.edu.unirv.lineup.ui.theme.OceanPrimary
import br.edu.unirv.lineup.ui.theme.ScheduledOrange
import br.edu.unirv.lineup.ui.viewmodel.MainViewModel

// ============================================================================
// RF011 — Moegas Subterrâneas e Comutação de Chaves AMV (RailBranchesScreen)
// ============================================================================
@Composable
fun RailBranchesScreen(vm: MainViewModel) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Moegas & Chaves AMV", style = MaterialTheme.typography.titleMedium)
        (vm.errorMessage ?: vm.successMessage)?.let { Text(it) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.railBranches, key = { it.code }) { branch ->
                var forecast by remember(branch.code, branch.forecastCarsPerDay) { mutableStateOf(branch.forecastCarsPerDay.toString()) }
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(branch.code, fontWeight = FontWeight.Bold); Text(branch.name)
                        Text("${branch.cargoType} • ${branch.dailyCapacityWagons} vagões/dia")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(branch.amvActive, { vm.toggleRailBranchAmv(branch.code,it) })
                            Text(if (branch.amvActive) "ABERTA / AMV Ativo" else "BYPASS / AMV Inativo")
                        }
                        PortField(forecast, { forecast = it.filter(Char::isDigit) }, "Previsão diária (vagões)")
                        Button(onClick = { forecast.toIntOrNull()?.let { vm.saveBranchForecast(branch.code,it) } }, enabled = forecast.toIntOrNull() != null && !vm.isLoading) { Text("Salvar previsão") }
                        if ((forecast.toIntOrNull() ?: 0) > branch.dailyCapacityWagons) {
                            Surface(color = androidx.compose.ui.graphics.Color(0xFFFFE082), shape = RoundedCornerShape(6.dp)) {
                                Text("Sobrecarga: previsão excede a capacidade nominal de ${branch.dailyCapacityWagons} vagões/dia.", Modifier.padding(8.dp), color = androidx.compose.ui.graphics.Color(0xFF5D4037))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RailAxesScreen(vm: MainViewModel) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Eixos & Pátios • 2,4 km / 140 vagões", style = MaterialTheme.typography.titleMedium)
        (vm.errorMessage ?: vm.successMessage)?.let { Text(it) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.railAxesYards, key = { it.code }) { axis ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(axis.code, fontWeight = FontWeight.Bold); Text(axis.name)
                        Text("${axis.operatorName} • ${axis.capacityDescription}")
                        Text(axis.status, color = if (axis.isActive) HighTideGreen else DangerZoneRed)
                        OutlinedButton(onClick = { vm.saveAxisStatus(axis.code, if (axis.isActive) "Interditado" else "Operacional (Fluxo Contínuo)") }, enabled = !vm.isLoading) {
                            Text(if (axis.isActive) "Interditar" else "Reabrir eixo")
                        }
                        if (!axis.isActive) Text("Contingência: tráfego interditado neste eixo.", color = DangerZoneRed)
                    }
                }
            }
        }
    }
}

// ============================================================================
// RF013 — Cadastro e Gestão de Locomotivas (RailLocomotivesScreen)
// ============================================================================
@Composable
fun RailLocomotivesScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<LocomotiveRecord?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<LocomotiveRecord?>(null) }

    val filtered = vm.locomotives.filter {
        matchesPortSearch(query, it.locomotiveCode, it.prefix, it.operatorName, it.model, it.corridor)
    }

    PortList(
        title = "Locomotivas & Frotas Cadastradas",
        query = query,
        onQuery = { query = it },
        searchLabel = "Buscar por código, operadora ou modelo...",
        rows = filtered,
        key = { it.locomotiveCode },
        busy = vm.isLoading,
        feedback = vm.errorMessage ?: vm.successMessage,
        onNew = {
            vm.clearMessages()
            editing = null
            showEditor = true
        }
    ) { loco ->
        val wagonCount = vm.wagons.count { it.locomotiveCode == loco.locomotiveCode }
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "${loco.locomotiveCode} (${loco.prefix})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${loco.model} • ${loco.powerHp} HP • ${loco.gauge}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "${loco.operatorName} (${loco.corridor})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    )
                    Text(
                        text = "Composição: $wagonCount vagões alocados",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = OceanPrimary
                    )
                }

                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = { vm.openWagonsModal(loco.locomotiveCode) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Vagões ($wagonCount)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Row {
                        IconButton(onClick = {
                            vm.clearMessages()
                            editing = loco
                            showEditor = true
                        }) {
                            Icon(Icons.Default.Edit, "Editar", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            vm.clearMessages()
                            deleting = loco
                        }) {
                            Icon(Icons.Default.Delete, "Excluir", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        LocomotiveEditor(vm, editing) { showEditor = false }
    }

    deleting?.let { loco ->
        ConfirmDeleteDialog("${loco.locomotiveCode} (${loco.prefix})", vm.isLoading, { deleting = null }) {
            deleting = null
            vm.deleteLocomotive(loco.locomotiveCode) {}
        }
    }
}

@Composable
private fun LocomotiveEditor(vm: MainViewModel, loco: LocomotiveRecord?, close: () -> Unit) {
    var code by remember { mutableStateOf(loco?.locomotiveCode.orEmpty()) }
    var prefix by remember { mutableStateOf(loco?.prefix.orEmpty()) }
    var model by remember { mutableStateOf(loco?.model ?: "Wabtec ES44ACi") }
    var gauge by remember { mutableStateOf(loco?.gauge ?: "1,60 m (Larga)") }
    var powerText by remember { mutableStateOf((loco?.powerHp ?: 4500).toString()) }
    var operator by remember { mutableStateOf(loco?.operatorName ?: "Rumo Logística") }
    var corridor by remember { mutableStateOf(loco?.corridor ?: "Mairinque-Santos") }
    val power = powerText.toIntOrNull()?.takeIf { it > 0 }

    PortEditor(
        title = if (loco == null) "Nova Locomotiva" else "Editar Locomotiva",
        busy = vm.isLoading,
        allowed = code.isNotBlank() && prefix.isNotBlank() && model.isNotBlank() && power != null,
        error = vm.errorMessage,
        onDismiss = close,
        onSave = {
            vm.saveLocomotive(
                LocomotiveRecord(
                    locomotiveCode = code.trim().uppercase(),
                    prefix = prefix.trim().uppercase(),
                    model = model.trim(),
                    gauge = gauge.trim(),
                    powerHp = checkNotNull(power),
                    operatorName = operator,
                    corridor = corridor.trim()
                ),
                editing = loco != null,
                done = close
            )
        }
    ) {
        PortField(code, { code = it }, "Código (ex: LOC-9042)", loco == null)
        PortField(prefix, { prefix = it }, "Prefixo (ex: RUMO-MT-01)")
        PortField(model, { model = it }, "Modelo")
        PortField(gauge, { gauge = it }, "Bitola (RN013)")
        PortField(powerText, { powerText = it.filter { c -> c.isDigit() } }, "Potência Nominal (HP)")
        PortSelect("Operador", operator, listOf("Rumo Logística", "MRS Logística", "Consórcio FIPS"), { it }) { operator = it }
        PortField(corridor, { corridor = it }, "Corredor / Eixo")
    }
}

// ============================================================================
// RF014 — Modal de Cadastro e Inspeção de Vagões (WagonsManagementModal)
// ============================================================================
@Composable
fun WagonsManagementModal(
    vm: MainViewModel,
    initialLocomotiveCode: String?,
    onDismiss: () -> Unit
) {
    var selectedLocoCode by remember {
        mutableStateOf(initialLocomotiveCode ?: vm.locomotives.firstOrNull()?.locomotiveCode.orEmpty())
    }
    var showAddWagon by remember { mutableStateOf(false) }

    val selectedLoco = vm.locomotives.firstOrNull { it.locomotiveCode == selectedLocoCode } ?: vm.locomotives.firstOrNull()
    if (selectedLoco != null && selectedLocoCode != selectedLoco.locomotiveCode) {
        selectedLocoCode = selectedLoco.locomotiveCode
    }

    val allocatedWagons = vm.wagons.filter { it.locomotiveCode == selectedLocoCode }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("🚂 Cadastro de Locomotiva & Vagões", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Malha Ferroviária Porto de Santos (FIPS)", style = MaterialTheme.typography.bodySmall)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Selecionar Locomotiva:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                if (vm.locomotives.isNotEmpty() && selectedLoco != null) {
                    PortSelect(
                        label = "Locomotiva",
                        selected = selectedLoco,
                        options = vm.locomotives,
                        display = { "${it.locomotiveCode} (${it.prefix})" }
                    ) {
                        selectedLocoCode = it.locomotiveCode
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Vagões da locomotiva (${allocatedWagons.size}):",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = { showAddWagon = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Text("Vagão", fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
                    }
                }

                if (allocatedWagons.isEmpty()) {
                    Text("Nenhum vagão acoplado nesta locomotiva.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(allocatedWagons, key = { it.wagonCode }) { wagon ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(wagon.wagonCode, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${wagon.product} • ${wagon.capacityTons} ton (${wagon.wagonType})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (wagon.isReverseLogistics) ScheduledOrange else OceanPrimary
                                        )
                                        Text(
                                            text = "${wagon.origin} → ${wagon.destination}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                                        )
                                    }
                                    IconButton(onClick = { vm.deleteWagon(wagon.wagonCode) }) {
                                        Icon(Icons.Default.Delete, "Remover vagão", tint = DangerZoneRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Fechar") }
        }
    )

    if (showAddWagon && selectedLoco != null) {
        var wagonCode by remember { mutableStateOf("HPT-${selectedLoco.locomotiveCode.substringAfter("-")}-%03d".format(allocatedWagons.size + 1)) }
        var wagonType by remember { mutableStateOf("Hopper HPT") }
        var product by remember { mutableStateOf("Soja em Grãos (Exportação)") }
        var capacityText by remember { mutableStateOf("105.0") }
        var origin by remember { mutableStateOf("Terminal Rondonópolis (MT)") }
        var destination by remember { mutableStateOf("Moega Subterrânea T39 — Outeirinhos (Santos)") }
        var isReverse by remember { mutableStateOf(false) }

        PortEditor(
            title = "Acoplar Vagão em ${selectedLoco.locomotiveCode}",
            busy = vm.isLoading,
            allowed = wagonCode.isNotBlank() && product.isNotBlank() && (capacityText.toDoubleOrNull() ?: 0.0) > 0,
            error = vm.errorMessage,
            onDismiss = { showAddWagon = false },
            onSave = {
                vm.saveWagon(
                    WagonRecord(
                        wagonCode = wagonCode.trim().uppercase(),
                        locomotiveCode = selectedLoco.locomotiveCode,
                        wagonType = if (isReverse) "Hopper Reverso" else wagonType,
                        product = product.trim(),
                        capacityTons = capacityText.replace(',', '.').toDoubleOrNull() ?: 105.0,
                        origin = origin.trim(),
                        destination = destination.trim(),
                        isReverseLogistics = isReverse
                    )
                ) {
                    showAddWagon = false
                }
            }
        ) {
            PortField(wagonCode, { wagonCode = it }, "Código do Vagão (ex: HPT-9042-008)")
            PortField(wagonType, { wagonType = it }, "Tipo (Hopper HPT / Graneleiro FHT)")
            PortField(product, { product = it }, "Mercadoria")
            PortField(capacityText, { capacityText = it }, "Capacidade (ton)")
            PortField(origin, { origin = it }, "Origem")
            PortField(destination, { destination = it }, "Moega / Terminal de Destino")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isReverse, onCheckedChange = {
                    isReverse = it
                    if (it) {
                        product = "Cloreto de Potássio / MAP (Retorno)"
                        origin = "Terminal Fertilizantes T16/T17 — Outeirinhos"
                        destination = "Terminal Rondonópolis (MT) — Rumo"
                    }
                })
                Text("Logística Reversa de Fertilizantes (RN014)", fontSize = 12.sp)
            }
        }
    }
}

// ============================================================================
// RF015 — Alocação de Vagões em Composições (RailAllocationScreen)
// ============================================================================
@Composable
fun RailAllocationScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<WagonAllocation?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<WagonAllocation?>(null) }

    val filtered = vm.wagonAllocations.filter {
        matchesPortSearch(query, it.wagonCode, it.locomotiveLabel, it.product, it.destinationHopper, "#%03d".format(it.position))
    }

    PortList(
        title = "Alocação de Vagões em Trens",
        query = query,
        onQuery = { query = it },
        searchLabel = "Buscar por vagão, locomotiva, carga ou moega...",
        rows = filtered,
        key = { it.id },
        busy = vm.isLoading,
        feedback = vm.errorMessage ?: vm.successMessage,
        onNew = {
            vm.clearMessages()
            editing = null
            showEditor = true
        }
    ) { item ->
        PortCard(
            name = "Posição #%03d • Vagão ${item.wagonCode}".format(item.position),
            details = listOf(
                "Locomotiva: ${item.locomotiveLabel}",
                "${item.product} • ${item.weightTons} t",
                "Destino: ${item.destinationHopper}"
            ),
            onEdit = {
                vm.clearMessages()
                editing = item
                showEditor = true
            },
            onDelete = {
                vm.clearMessages()
                deleting = item
            }
        )
    }

    if (showEditor) {
        AllocationEditor(vm, editing) { showEditor = false }
    }

    deleting?.let { item ->
        ConfirmDeleteDialog("Posição #%03d • ${item.wagonCode}".format(item.position), vm.isLoading, { deleting = null }) {
            deleting = null
            vm.deleteAllocation(item.id) {}
        }
    }
}

@Composable
private fun AllocationEditor(vm: MainViewModel, item: WagonAllocation?, close: () -> Unit) {
    var positionText by remember { mutableStateOf((item?.position ?: (vm.wagonAllocations.size + 1)).toString()) }
    var wagonCode by remember { mutableStateOf(item?.wagonCode.orEmpty()) }
    var selectedLoco by remember {
        mutableStateOf(vm.locomotives.firstOrNull { it.locomotiveCode == item?.locomotiveCode } ?: vm.locomotives.firstOrNull())
    }
    var product by remember { mutableStateOf(item?.product ?: "Soja em Grãos (Exportação)") }
    var weightText by remember { mutableStateOf((item?.weightTons ?: 105.0).toString()) }
    var hopper by remember { mutableStateOf(item?.destinationHopper ?: "Moega T39") }

    val pos = positionText.toIntOrNull()?.takeIf { it in 1..140 }
    val weight = weightText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }

    PortEditor(
        title = if (item == null) "Nova Alocação Sequencial" else "Editar Alocação",
        busy = vm.isLoading,
        allowed = pos != null && wagonCode.isNotBlank() && selectedLoco != null && weight != null,
        error = vm.errorMessage,
        onDismiss = close,
        onSave = {
            val loco = checkNotNull(selectedLoco)
            vm.saveAllocation(
                WagonAllocation(
                    id = item?.id ?: 0L,
                    position = checkNotNull(pos),
                    wagonCode = wagonCode.trim().uppercase(),
                    locomotiveCode = loco.locomotiveCode,
                    locomotiveLabel = "${loco.locomotiveCode} (${loco.prefix})",
                    product = product.trim(),
                    weightTons = checkNotNull(weight),
                    destinationHopper = hopper.trim()
                ),
                editing = item != null,
                done = close
            )
        }
    ) {
        PortField(positionText, { positionText = it.filter { c -> c.isDigit() } }, "Posição Cardinal na Composição (1..140)")
        PortField(wagonCode, { wagonCode = it }, "Código do Vagão")
        if (vm.locomotives.isNotEmpty() && selectedLoco != null) {
            PortSelect("Locomotiva", selectedLoco!!, vm.locomotives, { "${it.locomotiveCode} (${it.prefix})" }) { selectedLoco = it }
        }
        PortField(product, { product = it }, "Mercadoria")
        PortField(weightText, { weightText = it }, "Peso (t)")
        PortField(hopper, { hopper = it }, "Moega de Destino")
    }
}

// ============================================================================
// RF016 — Programação de Chegada de Locomotivas (RailArrivalsScreen)
// ============================================================================
@Composable
fun RailArrivalsScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<TrainArrivalRecord?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TrainArrivalRecord?>(null) }

    val selectedHour = vm.selectedPeraHour
    val filtered = vm.railArrivals.filter {
        matchesPortSearch(
            query,
            it.locomotiveCode,
            it.locomotiveModel,
            it.prefix, it.arrivalCode,
            it.cargoProduct,
            it.destinationHopper,
            it.statusAtHour(selectedHour)
        )
    }

    PortList(
        title = "Chegada de Locomotivas na Pera",
        query = query,
        onQuery = { query = it },
        searchLabel = "Buscar por locomotiva, carga, moega ou status...",
        rows = filtered,
        key = { it.id },
        busy = vm.isLoading,
        feedback = vm.errorMessage ?: vm.successMessage,
        onNew = {
            vm.clearMessages()
            editing = null
            showEditor = true
        }
    ) { arrival ->
        val status = arrival.statusAtHour(selectedHour)
        val badgeColor = when {
            arrival.isOccupyingAt(selectedHour) -> OceanPrimary
            selectedHour >= arrival.endHour -> HighTideGreen
            arrival.isApproachingAt(selectedHour) -> ScheduledOrange
            else -> MaterialTheme.colorScheme.primary
        }

        PortCard(
            name = "${arrival.locomotiveCode} • ${arrival.locomotiveModel} (${arrival.prefix})",
            details = listOf(
                "Horário: ${arrival.formattedWindow()} • ${arrival.date}",
                "${arrival.cargoProduct} • ${arrival.wagonCount} vagões • ${arrival.totalTonnage} t",
                "Destino: ${arrival.destinationHopper}"
            ),
            badge = status,
            badgeColor = badgeColor,
            onEdit = {
                vm.clearMessages()
                editing = arrival
                showEditor = true
            },
            onDelete = {
                vm.clearMessages()
                deleting = arrival
            }
        )
    }

    if (showEditor) {
        RailArrivalEditor(vm, editing) { showEditor = false }
    }

    deleting?.let { arrival ->
        ConfirmDeleteDialog("${arrival.prefix} (${arrival.locomotiveCode})", vm.isLoading, { deleting = null }) {
            deleting = null
            vm.deleteRailArrival(arrival.id) {}
        }
    }
}

@Composable
private fun RailArrivalEditor(vm: MainViewModel, item: TrainArrivalRecord?, close: () -> Unit) {
    var prefix by remember { mutableStateOf(item?.prefix ?: "RUMO-MT-0407") }
    var locoCode by remember { mutableStateOf(item?.locomotiveCode ?: "LOC-9042") }
    var locoModel by remember { mutableStateOf(item?.locomotiveModel ?: "Wabtec ES44ACi") }
    var operator by remember { mutableStateOf(item?.operatorName ?: "Rumo Logística") }
    var axis by remember { mutableStateOf(item?.trunkAxis ?: "Eixo Sul — Rumo (Mairinque-Santos)") }
    var date by remember { mutableStateOf(item?.date ?: vm.selectedPeraDate) }
    var startHourText by remember { mutableStateOf("%02d:%02d".format(item?.startHour ?: 0,item?.startMinute ?: 0)) }
    var arrivalCode by remember { mutableStateOf(item?.arrivalCode ?: "") }
    var operationStatus by remember { mutableStateOf(item?.operationStatus ?: "Programada") }
    var endHourText by remember { mutableStateOf("%02d:%02d".format(item?.endHour ?: 4,item?.endMinute ?: 0)) }
    var product by remember { mutableStateOf(item?.cargoProduct ?: "Soja em Grãos") }
    var wagonsText by remember { mutableStateOf((item?.wagonCount ?: 136).toString()) }
    var tonnageText by remember { mutableStateOf((item?.totalTonnage ?: 13600).toString()) }
    var hopper by remember { mutableStateOf(item?.destinationHopper ?: "Moega Subterrânea T39 — Outeirinhos (Pera)") }

    val startTime = br.edu.unirv.lineup.data.model.QuarterHour.parse(startHourText)
    val startH = startTime?.let { it / 4 }
    val endTime = br.edu.unirv.lineup.data.model.QuarterHour.parse(endHourText)
    val endH = endTime?.let { it / 4 }
    val wagons = wagonsText.toIntOrNull()
    val tons = tonnageText.toIntOrNull()

    val valid = prefix.isNotBlank() && locoCode.isNotBlank() &&
        startH != null && endH != null && startH in 0..23 && endH in 1..24 && endTime!! > startTime!! &&
        wagons != null && wagons in 1..140 && tons != null && tons > 0

    PortEditor(
        title = if (item == null) "Nova Janela de Chegada na Pera" else "Editar Chegada na Pera",
        busy = vm.isLoading,
        allowed = valid,
        error = vm.errorMessage,
        onDismiss = close,
        onSave = {
            val wCount = checkNotNull(wagons)
            val lengthKm = ((wCount / 140.0) * 2.4 * 10.0).toInt() / 10.0
            vm.saveRailArrival(
                TrainArrivalRecord(
                    id = item?.id ?: 0L,
                    prefix = prefix.trim().uppercase(),
                    locomotiveCode = locoCode.trim().uppercase(),
                    locomotiveModel = locoModel.trim(),
                    operatorName = operator,
                    trunkAxis = axis.trim(),
                    date = date.trim(),
                    startHour = checkNotNull(startH),
                    endHour = checkNotNull(endH),
                    cargoProduct = product.trim(),
                    wagonCount = wCount,
                    totalTonnage = checkNotNull(tons),
                    lengthKm = lengthKm.coerceIn(0.2, 2.4),
                    destinationHopper = hopper.trim(),
                    branchCode = item?.branchCode ?: "RAMAL-01",
                    startMinute = (startTime!! % 4) * 15, endMinute = (endTime!! % 4) * 15,
                    operationStatus = operationStatus, arrivalCode = arrivalCode.trim().uppercase()
                ),
                editing = item != null,
                done = close
            )
        }
    ) {
        PortField(arrivalCode, { arrivalCode = it }, "Código da chegada (vazio = automático)", item == null)
        PortSelect("Status", operationStatus, listOf("Programada", "Ocupando a Pera (Em Operação)", "Em Aproximação (Descendo a Serra)", "Concluída / Escoada"), { it }) { operationStatus = it }
        PortField(prefix, { prefix = it }, "Prefixo do Trem (ex: RUMO-MT-0407)")
        PortField(locoCode, { locoCode = it }, "Código da Locomotiva")
        PortField(locoModel, { locoModel = it }, "Modelo da Locomotiva")
        PortField(axis, { axis = it }, "Eixo Tronco (Serra do Mar)")
        PortField(date, { date = it }, "Data (dd/MM/yyyy)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                PortField(startHourText, { startHourText = it }, "Início (HH:mm)")
            }
            Box(Modifier.weight(1f)) {
                PortField(endHourText, { endHourText = it }, "Fim (HH:mm, até 24:00)")
            }
        }
        PortField(product, { product = it }, "Carga")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                PortField(wagonsText, { wagonsText = it.filter { c -> c.isDigit() } }, "Vagões (máx. 140 - RN010)")
            }
            Box(Modifier.weight(1f)) {
                PortField(tonnageText, { tonnageText = it.filter { c -> c.isDigit() } }, "Tonelagem (t)")
            }
        }
        PortField(hopper, { hopper = it }, "Moega / Terminal de Destino")
    }
}
