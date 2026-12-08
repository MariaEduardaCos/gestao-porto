package br.edu.unirv.lineup.ui.screens.highway

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.unirv.lineup.data.model.HighwayCargoItem
import br.edu.unirv.lineup.data.model.HighwayDirection
import br.edu.unirv.lineup.data.model.QuarterHour
import br.edu.unirv.lineup.data.model.RegisteredTruck
import br.edu.unirv.lineup.data.model.TruckSchedule
import br.edu.unirv.lineup.ui.components.ConfirmDeleteDialog
import br.edu.unirv.lineup.ui.components.PortEditor
import br.edu.unirv.lineup.data.model.HighwayLine
import br.edu.unirv.lineup.ui.components.PortField
import br.edu.unirv.lineup.ui.components.PortList
import br.edu.unirv.lineup.ui.components.PortSelect
import br.edu.unirv.lineup.ui.components.matchesPortSearch
import br.edu.unirv.lineup.ui.theme.OceanPrimary
import br.edu.unirv.lineup.ui.theme.OceanSecondary
import br.edu.unirv.lineup.ui.theme.ScheduledOrange
import br.edu.unirv.lineup.ui.viewmodel.MainViewModel

/** Cor por setor para os badges de doca (RF018). */
private val sectorColors = mapOf(
    "SET-01" to Color(0xFF16A34A),
    "SET-02" to Color(0xFF0284C7),
    "SET-03" to Color(0xFF7C3AED),
    "SET-04" to Color(0xFFEA580C),
    "SET-05" to Color(0xFF0D9488),
    "SET-06" to Color(0xFFDB2777)
)

private fun directionColor(direction: HighwayDirection) =
    if (direction == HighwayDirection.UNLOAD) OceanPrimary else ScheduledOrange

@Composable
private fun Muted(text: String, color: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Badge(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun EditDeleteButtons(name: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row {
        IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Editar $name", tint = MaterialTheme.colorScheme.primary) }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Excluir $name", tint = MaterialTheme.colorScheme.error) }
    }
}

// ============================================================================
// RF018 — Consulta das 180 Docas e Gates (HighwayDocksScreen)
// ============================================================================
@Composable
fun HighwayDocksScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<HighwayLine?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HighwayLine?>(null) }
    val rows = vm.highwayLines.filter { matchesPortSearch(query,it.code,it.sectorName,it.cargoProfile) }
    PortList("Docas & Gates Rodoviários",query,{ query=it },"Buscar código, setor ou perfil", rows,{it.code},vm.isLoading,vm.errorMessage ?: vm.successMessage,
        { editing=null; vm.clearMessages(); showEditor=true }) { line ->
        br.edu.unirv.lineup.ui.components.PortCard(line.displayName,listOf(line.sectorName,line.cargoProfile,"${line.trucks.size} agendamentos"),onEdit={editing=line;vm.clearMessages();showEditor=true},onDelete={deleting=line})
    }
    if (showEditor) {
        var number by remember { mutableStateOf((editing?.number ?: ((vm.highwayLines.maxOfOrNull { it.number } ?: 180)+1)).toString()) }
        var profile by remember { mutableStateOf(editing?.cargoProfile ?: "Contêineres • 8 operações/h") }
        val sectors=vm.highwaySectors.filterNot { it.isRegulatorYard }
        var sector by remember { mutableStateOf(sectors.firstOrNull { it.code==editing?.sectorCode } ?: sectors.lastOrNull()) }
        PortEditor(if(editing==null) "Nova doca/gate" else "Editar doca",vm.isLoading,(number.toIntOrNull() ?: 0)>0 && sector!=null && profile.isNotBlank(),vm.errorMessage,{showEditor=false},{
            val n=number.toIntOrNull() ?: return@PortEditor
            vm.saveHighwayLine(HighwayLine(QuarterHour.lineCode(n),n,sector!!.code,sector!!.name,profile,editing?.trucks.orEmpty()),editing!=null){showEditor=false}
        }) {
            PortField(number,{number=it.filter(Char::isDigit)},"Número da doca",editing==null)
            Text("Código: LINHA-${number.padStart(3,'0')}")
            sector?.let { selected -> PortSelect("Setor",selected,sectors,{it.name}){sector=it} }
            PortField(profile,{profile=it},"Perfil e capacidade operacional")
        }
    }
    deleting?.let { line -> ConfirmDeleteDialog(line.displayName,vm.isLoading,{deleting=null}) {deleting=null;vm.deleteHighwayLine(line.number){} } }
}

// ============================================================================
// RF019 — Setores Logísticos e Ecopátio Regulador (HighwaySectorsScreen)
// ============================================================================
@Composable
fun HighwaySectorsScreen(vm: MainViewModel) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text("Setores Portuários & Ecopátio Regulador", style = MaterialTheme.typography.titleMedium)
            Muted("6 setores operacionais • ${QuarterHour.TOTAL_LINES} docas/gates • Ecopátio Cubatão / Imigrantes")
        }
        items(vm.highwaySectors, key = { it.code }) { sector ->
            val docks = vm.highwayLines.count { it.sectorCode == sector.code }
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(sector.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Muted("${sector.code} • Acesso: ${sector.accessRoad}")
                        Muted(
                            if (sector.isRegulatorYard) sector.capacityDescription
                            else "Capacidade: ${sector.capacityDescription} ($docks cadastradas)"
                        )
                    }
                    Badge(sector.status, if (sector.isRegulatorYard) OceanSecondary else Color(0xFF16A34A))
                }
            }
        }
    }
}

// ============================================================================
// RF020 — Caminhões e Frotas (HighwayTrucksScreen)
// ============================================================================
@Composable
fun HighwayTrucksScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var editor by remember { mutableStateOf<RegisteredTruck?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<RegisteredTruck?>(null) }
    val rows = remember(vm.registeredTrucks, query) {
        vm.registeredTrucks.filter { matchesPortSearch(query, it.plate, it.fleetLabel, it.carrier, it.configuration, it.truckCode) }
    }
    val scheduleCount = remember(vm.highwayAppointments) { vm.highwayAppointments.groupingBy { it.truckCode }.eachCount() }

    PortList(
        title = "Caminhões & Frotas",
        subtitle = "${vm.registeredTrucks.size} veículos cadastrados no sistema",
        query = query, onQuery = { query = it },
        searchLabel = "Buscar por placa, frota ou transportadora...",
        rows = rows, key = { it.truckCode }, busy = vm.isLoading,
        feedback = vm.errorMessage ?: vm.successMessage,
        onNew = { vm.clearMessages(); editor = null; showEditor = true }
    ) { truck ->
        ElevatedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("🚚 ${truck.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Muted(truck.carrier)
                    Muted("Configuração: ${truck.configurationLabel}")
                    Muted("Padrão: ↓ ${truck.defaultUnloadCargo.ifBlank { "—" }} | ↑ ${truck.defaultReturnCargo.ifBlank { "Vazio" }}")
                    Text("${scheduleCount[truck.truckCode] ?: 0} agendamentos no mês", fontSize = 11.sp, color = OceanPrimary)
                }
                EditDeleteButtons(truck.title,
                    onEdit = { vm.clearMessages(); editor = truck; showEditor = true },
                    onDelete = { vm.clearMessages(); deleting = truck })
            }
        }
    }

    if (showEditor) TruckEditor(vm, editor) { showEditor = false }
    deleting?.let { truck ->
        val linked = scheduleCount[truck.truckCode] ?: 0
        ConfirmDeleteDialog("${truck.title} e seus $linked agendamentos", vm.isLoading, { deleting = null }) {
            deleting = null
            vm.deleteRegisteredTruck(truck.truckCode)
        }
    }
}

@Composable
private fun TruckEditor(vm: MainViewModel, truck: RegisteredTruck?, close: () -> Unit) {
    val configs = listOf("Rodotrem" to 74.0, "Bitrem" to 57.0, "Vanderléia" to 48.5, "Carreta LS" to 41.5)
    val unloadNames = remember(vm.highwayCargos) { vm.highwayCargos.filter { it.direction == HighwayDirection.UNLOAD }.map { it.name } }
    val returnNames = remember(vm.highwayCargos) { listOf("") + vm.highwayCargos.filter { it.direction == HighwayDirection.RETURN }.map { it.name } }

    var plate by remember { mutableStateOf(truck?.plate.orEmpty()) }
    var fleet by remember { mutableStateOf(truck?.fleetNumber?.toString() ?: ((vm.registeredTrucks.maxOfOrNull { it.fleetNumber } ?: 100) + 1).toString()) }
    var carrier by remember { mutableStateOf(truck?.carrier.orEmpty()) }
    var config by remember { mutableStateOf(configs.firstOrNull { it.first == truck?.configuration } ?: configs.first()) }
    var unload by remember { mutableStateOf(truck?.defaultUnloadCargo ?: unloadNames.firstOrNull().orEmpty()) }
    var ret by remember { mutableStateOf(truck?.defaultReturnCargo.orEmpty()) }

    val plateOk = RegisteredTruck.isValidPlate(plate)
    val fleetNumber = fleet.toIntOrNull()?.takeIf { it > 0 }
    PortEditor(
        title = if (truck == null) "Novo Caminhão" else "Editar ${truck.title}",
        busy = vm.isLoading,
        allowed = plateOk && fleetNumber != null && carrier.isNotBlank(),
        error = vm.errorMessage ?: if (plate.isNotBlank() && !plateOk) "RN019: use o padrão Mercosul, ex.: KLM-7N45." else null,
        onDismiss = close,
        onSave = {
            val code = truck?.truckCode ?: "TRK-%03d".format(
                (vm.registeredTrucks.mapNotNull { it.truckCode.removePrefix("TRK-").toIntOrNull() }.maxOrNull() ?: 0) + 1
            )
            vm.saveRegisteredTruck(
                RegisteredTruck(code, plate, checkNotNull(fleetNumber), carrier.trim(), config.first, config.second, unload, ret),
                editing = truck != null, done = close
            )
        }
    ) {
        PortField(plate, { plate = it.uppercase() }, "Placa Mercosul (ex.: KLM-7N45)")
        PortField(fleet, { fleet = it.filter(Char::isDigit) }, "Número da frota")
        PortField(carrier, { carrier = it }, "Transportadora")
        PortSelect("Configuração", config, configs, { "${it.first} (${it.second} t)" }) { config = it }
        if (unloadNames.isNotEmpty()) PortSelect("Padrão ↓", unload, unloadNames, { it }) { unload = it }
        PortSelect("Padrão ↑", ret, returnNames, { it.ifBlank { "Sem retorno (vazio)" } }) { ret = it }
    }
}

// ============================================================================
// RF021 — Catálogo de Cargas Rodoviárias (HighwayCargosScreen)
// ============================================================================
@Composable
fun HighwayCargosScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var editor by remember { mutableStateOf<HighwayCargoItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HighwayCargoItem?>(null) }
    val rows = remember(vm.highwayCargos, query) {
        vm.highwayCargos.filter { matchesPortSearch(query, it.name, it.cargoCode, it.equipment, it.direction.label) }
    }

    PortList(
        title = "Cargas Rodoviárias (Descarga & Retorno)",
        subtitle = "${vm.highwayCargos.size} produtos movimentados",
        query = query, onQuery = { query = it },
        searchLabel = "Buscar por carga, código ou equipamento...",
        rows = rows, key = { it.cargoCode }, busy = vm.isLoading,
        feedback = vm.errorMessage ?: vm.successMessage,
        onNew = { vm.clearMessages(); editor = null; showEditor = true }
    ) { cargo ->
        ElevatedCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(cargo.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Muted(cargo.cargoCode)
                        Badge(cargo.direction.label, directionColor(cargo.direction))
                    }
                    Muted("Equipamento: ${cargo.equipment}")
                    Muted("Dwell Time: ${cargo.dwellLabel}")
                }
                EditDeleteButtons(cargo.name,
                    onEdit = { vm.clearMessages(); editor = cargo; showEditor = true },
                    onDelete = { vm.clearMessages(); deleting = cargo })
            }
        }
    }

    if (showEditor) CargoEditor(vm, editor) { showEditor = false }
    deleting?.let { cargo ->
        ConfirmDeleteDialog(cargo.name, vm.isLoading, { deleting = null }) {
            deleting = null
            vm.deleteHighwayCargo(cargo.cargoCode)
        }
    }
}

@Composable
private fun CargoEditor(vm: MainViewModel, cargo: HighwayCargoItem?, close: () -> Unit) {
    val equipments = listOf("Tombador", "Moega", "Guindaste")
    var code by remember {
        mutableStateOf(cargo?.cargoCode ?: "RCG-%02d".format(
            (vm.highwayCargos.mapNotNull { it.cargoCode.removePrefix("RCG-").toIntOrNull() }.maxOrNull() ?: 0) + 1))
    }
    var name by remember { mutableStateOf(cargo?.name.orEmpty()) }
    var direction by remember { mutableStateOf(cargo?.direction ?: HighwayDirection.UNLOAD) }
    var equipment by remember { mutableStateOf(cargo?.equipment ?: equipments.first()) }
    var dwell by remember { mutableStateOf((cargo?.dwellSlots ?: 12).toString()) }
    val dwellSlots = dwell.toIntOrNull()?.takeIf { it in 1..QuarterHour.SLOTS_PER_DAY }

    PortEditor(
        title = if (cargo == null) "Nova Carga Rodoviária" else "Editar ${cargo.cargoCode}",
        busy = vm.isLoading,
        allowed = code.isNotBlank() && name.isNotBlank() && dwellSlots != null,
        error = vm.errorMessage,
        onDismiss = close,
        onSave = {
            vm.saveHighwayCargo(
                HighwayCargoItem(code.trim().uppercase(), name.trim(), direction, equipment, checkNotNull(dwellSlots)),
                editing = cargo != null, done = close
            )
        }
    ) {
        PortField(code, { code = it }, "Código (ex.: RCG-12)", enabled = cargo == null)
        PortField(name, { name = it }, "Produto")
        PortSelect("Sentido", direction, HighwayDirection.entries, { it.label }) { direction = it }
        PortSelect("Equipamento", equipment, equipments, { it }) { equipment = it }
        PortField(dwell, { dwell = it.filter(Char::isDigit) }, "Dwell time em slots de 15 min (1..96)")
        dwellSlots?.let { Muted("= ${QuarterHour.duration(it)} de permanência (RN018)") }
    }
}

// ============================================================================
// RF022 — Agendamentos em Janelas de 15 Minutos (HighwayAppointmentsScreen)
// ============================================================================
@Composable
fun HighwayAppointmentsScreen(vm: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var target by remember { mutableStateOf<AppointmentTarget?>(null) }
    var deleting by remember { mutableStateOf<TruckSchedule?>(null) }
    val sectorByLine = remember(vm.highwayLines) { vm.highwayLines.associate { it.code to it.sectorName } }
    val rows = remember(vm.highwayAppointments, query) {
        if (query.isBlank()) vm.highwayAppointments
        else vm.highwayAppointments.filter {
            matchesPortSearch(query, it.plate, "Frota #${it.fleetNumber}", it.lineCode, it.unloadCargo, it.returnCargo,
                sectorByLine[it.lineCode].orEmpty())
        }
    }

    HighwayFeedbackHost(vm, suppress = target != null) {
        PortList(
            title = "Agendamentos Rodoviários (Janelas de 15 min)",
            subtitle = "${vm.highwayAppointments.size} agendamentos no mês" +
                if (query.isNotBlank()) " • ${rows.size} encontrados" else "",
            query = query, onQuery = { query = it },
            searchLabel = "Buscar por placa, frota, doca ou produto...",
            rows = rows, key = { it.id }, busy = vm.isLoading, feedback = null,
            onNew = if (vm.registeredTrucks.isEmpty()) null else {
                { vm.clearMessages(); target = AppointmentTarget.New(null, vm.selectedHighwayDay) }
            }
        ) { s ->
            val line = vm.highwayLine(s.lineCode)
            ElevatedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("🚚 ${s.label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Muted("Doca: ${line?.displayName ?: s.lineCode} (${sectorByLine[s.lineCode].orEmpty()})", OceanPrimary)
                        Muted("Janela: ${s.windowLabel}")
                        Muted("↓ ${s.unloadCargo} | ↑ ${s.returnCargo.ifBlank { "Vazio" }} (%.1f t)".format(java.util.Locale.US, s.pbtcTons))
                    }
                    EditDeleteButtons(s.label,
                        onEdit = { vm.clearMessages(); target = AppointmentTarget.Edit(s) },
                        onDelete = { vm.clearMessages(); deleting = s })
                }
            }
        }
    }

    target?.let { TruckAppointmentDialog(vm, it) { target = null } }
    deleting?.let { s ->
        ConfirmDeleteDialog("${s.label} — ${s.windowLabel}", vm.isLoading, { deleting = null }) {
            deleting = null
            vm.deleteTruck(s.id)
        }
    }
}
