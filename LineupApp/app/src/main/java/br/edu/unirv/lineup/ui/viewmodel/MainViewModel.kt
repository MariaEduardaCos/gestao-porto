package br.edu.unirv.lineup.ui.viewmodel

import android.app.Application
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.edu.unirv.lineup.data.local.TideCsvParser
import br.edu.unirv.lineup.data.model.PortCargoCatalogItem
import br.edu.unirv.lineup.data.model.Berth
import br.edu.unirv.lineup.data.model.CargoCategory
import br.edu.unirv.lineup.data.model.LineupKpiMetrics
import br.edu.unirv.lineup.data.model.RegisteredVessel
import br.edu.unirv.lineup.data.model.ShipSchedule
import br.edu.unirv.lineup.data.model.LocomotiveRecord
import br.edu.unirv.lineup.data.model.RailAxisYard
import br.edu.unirv.lineup.data.model.RailTerminalBranch
import br.edu.unirv.lineup.data.model.TideTable
import br.edu.unirv.lineup.data.model.TrainArrivalRecord
import br.edu.unirv.lineup.data.model.WagonAllocation
import br.edu.unirv.lineup.data.model.WagonRecord
import br.edu.unirv.lineup.data.repository.RailRepository
import br.edu.unirv.lineup.data.repository.HighwayRepository
import br.edu.unirv.lineup.data.model.HighwayCargoItem
import br.edu.unirv.lineup.data.model.HighwayLine
import br.edu.unirv.lineup.data.model.HighwayRules
import br.edu.unirv.lineup.data.model.HighwaySector
import br.edu.unirv.lineup.data.model.QuarterHour
import br.edu.unirv.lineup.data.model.RegisteredTruck
import br.edu.unirv.lineup.data.model.TruckSchedule
import br.edu.unirv.lineup.data.remote.BackendApiClient
import br.edu.unirv.lineup.data.remote.BackendConfig
import br.edu.unirv.lineup.data.remote.RailDates
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import br.edu.unirv.lineup.data.repository.PortRepository
import br.edu.unirv.lineup.ui.navigation.Screen
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val config = BackendConfig(application)
    private val apiClient = BackendApiClient(config)
    val repository = PortRepository(application, config, apiClient)
    val railRepository = RailRepository(application, config, apiClient)
    val highwayRepository = HighwayRepository(application, config, apiClient)

    // Estado Geral da UI
    var currentScreen by mutableStateOf<Screen>(Screen.Lineup)
    var isOnline by mutableStateOf(false)
    var isMockMode by mutableStateOf(config.isMockMode)
    var isLoading by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var successMessage by mutableStateOf<String?>(null)

    // Dados Carregados
    var allBerths by mutableStateOf<List<Berth>>(emptyList())
        private set
    private var isSavingSchedule = false
    var tideTables = mutableStateListOf<TideTable>()
    var activeTideTable by mutableStateOf<TideTable?>(null)
    var vessels by mutableStateOf<List<RegisteredVessel>>(emptyList())
        private set
    var cargos by mutableStateOf<List<PortCargoCatalogItem>>(emptyList())
        private set

    // Estado do Módulo Ferrovia (RF010 a RF016)
    var railBranches by mutableStateOf<List<RailTerminalBranch>>(emptyList())
        private set
    var railAxesYards by mutableStateOf<List<RailAxisYard>>(emptyList())
        private set
    var locomotives by mutableStateOf<List<LocomotiveRecord>>(emptyList())
        private set
    var wagons by mutableStateOf<List<WagonRecord>>(emptyList())
        private set
    var wagonAllocations by mutableStateOf<List<WagonAllocation>>(emptyList())
        private set
    var railArrivals by mutableStateOf<List<TrainArrivalRecord>>(emptyList())
        private set
    var selectedPeraDate by mutableStateOf("04/11/2026")
    var selectedPeraHour by mutableIntStateOf(9)
        private set
    /** Trens ativos na Pera para a data/hora selecionadas (RN011), vindos de GET /api/rail/pera/state ou filtro local. */
    var peraActiveTrains by mutableStateOf<List<TrainArrivalRecord>>(emptyList())
        private set
    var peraDailySchedule by mutableStateOf<List<TrainArrivalRecord>>(emptyList())
        private set
    var isTestingConnection by mutableStateOf(false)
        private set
    var connectionTestResult by mutableStateOf<Pair<Boolean, String>?>(null)
        private set
    private var peraStateJob: kotlinx.coroutines.Job? = null

    fun selectPeraDate(date: String) {
        try {
            selectedPeraDate = RailDates.formatted(date)
            peraActiveTrains = emptyList()
            peraDailySchedule = emptyList()
            refreshPeraState()
        } catch (_: java.time.format.DateTimeParseException) {
            errorMessage = "Informe uma data válida no formato dd/MM/aaaa."
        }
    }

    fun selectPeraHour(hour: Int) {
        val h = hour.coerceIn(0, 23)
        if (h == selectedPeraHour && peraActiveTrains.isNotEmpty()) return
        selectedPeraHour = h
        refreshPeraState()
    }

    fun refreshPeraState() {
        peraStateJob?.cancel()
        val date = selectedPeraDate
        val hour = selectedPeraHour
        peraStateJob = viewModelScope.launch {
            try {
                val normalizedDate = RailDates.formatted(date)
                val state = railRepository.getPeraState(normalizedDate, hour)
                if (date == selectedPeraDate && hour == selectedPeraHour) {
                    peraActiveTrains = state.activeTrains
                    peraDailySchedule = state.dailySchedule
                    railBranches = state.branches
                    if (apiClient.lastReadUsedFallback) isOnline = false
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (date == selectedPeraDate && hour == selectedPeraHour) {
                    peraActiveTrains = emptyList()
                    peraDailySchedule = emptyList()
                    errorMessage = "Falha ao consultar a Pera: ${e.localizedMessage}"
                    isOnline = false
                }
            }
        }
    }
    // Estado do Módulo Rodovia (RF017 a RF022)
    var highwayLines by mutableStateOf<List<HighwayLine>>(emptyList())
        private set
    var highwaySectors by mutableStateOf<List<HighwaySector>>(emptyList())
        private set
    var registeredTrucks by mutableStateOf<List<RegisteredTruck>>(emptyList())
        private set
    var highwayCargos by mutableStateOf<List<HighwayCargoItem>>(emptyList())
        private set
    var selectedHighwayDay by mutableIntStateOf(1)
        private set
    var highwayPage by mutableIntStateOf(1)
        private set
    val highwayPageSize = 5

    val highwayTotalPages: Int
        get() = max(1, ceil(highwayLines.size / highwayPageSize.toDouble()).toInt())

    /** 5 docas por página (36 páginas) para manter o Canvas leve (RNF001 / RNF009). */
    val highwayPageLines: List<HighwayLine>
        get() = highwayLines.drop((highwayPage - 1) * highwayPageSize).take(highwayPageSize)

    /** Todos os agendamentos em ordem cronológica (RF022). Recalculado só quando as docas mudam. */
    val highwayAppointments: List<TruckSchedule> by derivedStateOf {
        highwayLines.asSequence().flatMap { it.trucks.asSequence() }
            .sortedWith(compareBy({ it.dayNumber }, { it.startSlot }, { it.lineCode }))
            .toList()
    }

    fun selectHighwayDay(day: Int) {
        selectedHighwayDay = day.coerceIn(1, QuarterHour.DAYS_PER_MONTH)
    }

    fun goToHighwayPage(page: Int) {
        highwayPage = page.coerceIn(1, highwayTotalPages)
    }

    fun highwayLine(code: String): HighwayLine? = highwayLines.firstOrNull { it.code == code }

    /** Validação reativa usada pelo TruckAppointmentDialog (RN016 / RN017). */
    fun validateTruckSchedule(schedule: TruckSchedule): String? =
        HighwayRules.validate(schedule, highwayLine(schedule.lineCode))

    fun addOrUpdateTruck(schedule: TruckSchedule, done: () -> Unit = {}) {
        val localError = if (isMockMode) validateTruckSchedule(schedule) else schedule.validateShape()
        localError?.let { errorMessage = it; return }
        changePortData("Agendamento ${schedule.plate} salvo em ${schedule.lineCode}.", done) {
            highwayRepository.saveSchedule(schedule)
            highwayLines = highwayRepository.getLines()
        }
    }

    fun deleteTruck(truckId: Long, done: () -> Unit = {}) =
        changePortData("Agendamento removido.", done) {
            highwayRepository.deleteSchedule(truckId)
            highwayLines = highwayRepository.getLines()
        }

    fun saveRegisteredTruck(truck: RegisteredTruck, editing: Boolean, done: () -> Unit = {}) {
        val normalized = truck.copy(plate = RegisteredTruck.normalizePlate(truck.plate))
        if (!RegisteredTruck.isValidPlate(normalized.plate)) {
            errorMessage = "RN019: placa ${truck.plate} fora do padrão Mercosul (ABC-1D23)."
            return
        }
        changePortData("Caminhão ${normalized.title} salvo.", done) {
            highwayRepository.saveTruck(normalized, editing)
            registeredTrucks = highwayRepository.getTrucks()
            highwayLines = highwayRepository.getLines() // placa/frota refletidas no Gantt
        }
    }

    /** RN024: remove o caminhão e atualiza o Gantt, já que seus agendamentos saem junto. */
    fun deleteRegisteredTruck(truckCode: String, done: () -> Unit = {}) =
        changePortData("Caminhão removido junto com seus agendamentos.", done) {
            highwayRepository.deleteTruck(truckCode)
            registeredTrucks = highwayRepository.getTrucks()
            highwayLines = highwayRepository.getLines()
        }

    fun saveHighwayCargo(cargo: HighwayCargoItem, editing: Boolean, done: () -> Unit = {}) =
        changePortData("Carga ${cargo.name} salva.", done) {
            highwayRepository.saveCargo(cargo, editing)
            highwayCargos = highwayRepository.getCargos()
        }

    fun deleteHighwayCargo(cargoCode: String, done: () -> Unit = {}) =
        changePortData("Carga removida.", done) {
            highwayRepository.deleteCargo(cargoCode)
            highwayCargos = highwayRepository.getCargos()
        }

    private suspend fun refreshHighwayData() {
        highwaySectors = highwayRepository.getSectors()
        highwayCargos = highwayRepository.getCargos()
        registeredTrucks = highwayRepository.getTrucks()
        highwayLines = highwayRepository.getLines()
        highwayPage = highwayPage.coerceIn(1, highwayTotalPages)
    }

    var showWagonsModal by mutableStateOf(false)
    var selectedLocomotiveForWagons by mutableStateOf<String?>(null)

    // Filtros e Paginação (RF003)
    var selectedCategories = mutableStateListOf<CargoCategory>()
    var searchQuery by mutableStateOf("")
    var currentPage by mutableIntStateOf(1)
    var pageSize by mutableIntStateOf(5)
        private set
    fun changePageSize(size: Int) { if (size in listOf(5, 10, 20, 60)) { pageSize = size; currentPage = 1 } }

    init {
        loadAllData()
    }

    fun loadAllData() {
        if (isLoading || isSavingSchedule) return
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                apiClient.lastReadUsedFallback = false
                // Checa status de conexão
                isOnline = repository.checkConnection()
                isMockMode = config.isMockMode

                // Carrega tábuas de marés
                refreshTides()
                vessels = repository.getVessels()
                cargos = repository.getCargos()

                // Carrega berços e suas programações
                refreshBerths()
                refreshRailData()
                refreshHighwayData()
                if (apiClient.lastReadUsedFallback) isOnline = false
            } catch (e: Exception) {
                errorMessage = "Erro ao carregar dados: ${e.localizedMessage}"
            } finally {
                isLoading = false
            }
        }
    }

    // Filtros e Busca
    val filteredBerths: List<Berth>
        get() {
            val query = searchQuery.trim().lowercase()
            return allBerths.filter { berth ->
                val matchesCategory = selectedCategories.isEmpty() || selectedCategories.contains(berth.category)
                val matchesSearch = query.isEmpty() ||
                        berth.id.lowercase().contains(query) ||
                        berth.name.lowercase().contains(query) ||
                        berth.sectorName.lowercase().contains(query) ||
                        berth.category.shortName.lowercase().contains(query) ||
                        berth.schedules.any { s ->
                            s.shipName.lowercase().contains(query) ||
                            s.loadingProduct.lowercase().contains(query) ||
                            s.unloadingProduct.lowercase().contains(query) ||
                            s.status.lowercase().contains(query)
                        }
                matchesCategory && matchesSearch
            }
        }

    val totalPages: Int
        get() = max(1, ceil(filteredBerths.size.toDouble() / pageSize).toInt())

    val pageBerths: List<Berth>
        get() {
            val safePage = currentPage.coerceIn(1, totalPages)
            val fromIndex = (safePage - 1) * pageSize
            val toIndex = min(fromIndex + pageSize, filteredBerths.size)
            return if (fromIndex < filteredBerths.size) {
                filteredBerths.subList(fromIndex, toIndex)
            } else {
                emptyList()
            }
        }

    // Cálculo dinâmico dos KPIs (KpiRow RF003)
    val metrics: LineupKpiMetrics
        get() {
            val visible = filteredBerths
            var totalShips = 0
            var totalTonnage = 0L
            var totalOccupiedDays = 0.0

            for (b in visible) {
                for (s in b.schedules) {
                    totalShips++
                    totalTonnage += s.tonnage
                    totalOccupiedDays += max(0.0, s.durationDays)
                }
            }

            val maxPossibleDays = max(1, visible.size) * 30.0
            val occupancyPercent = if (visible.isEmpty()) 0.0 else min(100.0, (totalOccupiedDays / maxPossibleDays) * 100.0)

            return LineupKpiMetrics(
                totalBerths = allBerths.size,
                visibleBerths = visible.size,
                totalScheduledShips = totalShips,
                totalTonnage = totalTonnage,
                averageOccupancyPercent = (occupancyPercent * 10.0).roundToInt() / 10.0,
                activeTideMonthKey = activeTideTable?.monthKey ?: "Novembro / 2026 (30 Dias)",
                lowTideDays = activeTideTable?.lowTideDays ?: emptySet()
            )
        }

    fun toggleCategoryFilter(cat: CargoCategory) {
        if (selectedCategories.contains(cat)) {
            selectedCategories.remove(cat)
        } else {
            selectedCategories.add(cat)
        }
        currentPage = 1
    }

    fun clearCategoryFilters() {
        selectedCategories.clear()
        currentPage = 1
    }

    fun updateSearchQuery(query: String) {
        searchQuery = query
        currentPage = 1
    }

    fun goToPage(page: Int) {
        currentPage = page.coerceIn(1, totalPages)
    }

    fun nextPage() {
        if (currentPage < totalPages) currentPage++
    }

    fun previousPage() {
        if (currentPage > 1) currentPage--
    }

    private suspend fun refreshTides() {
        val levels = repository.getTideTables()
        tideTables.clear()
        tideTables.addAll(levels)
        activeTideTable = levels.firstOrNull { it.activeMonth } ?: levels.firstOrNull()
    }

    fun switchTideTable(tideId: Long) = changePortData("Tábua de marés alterada.") {
        repository.setActiveTide(tideId)
        refreshTides()
        refreshBerths()
                refreshRailData()
    }

    fun saveTide(label: String, fileName: String, csv: String, existing: TideTable?, onSaved: () -> Unit) =
        changePortData("Tábua de marés salva.", onSaved) {
            val key = existing?.monthKey ?: "$label (30 Dias)"
            require(existing != null || tideTables.none { it.monthKey.equals(key, true) }) { "Esse mês já está cadastrado." }
            val readings = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { TideCsvParser.parse(csv) }
            val table = TideTable(existing?.id ?: 0, key, label, fileName,
                existing?.activeMonth ?: tideTables.isEmpty()).withMeasurements(readings)
            repository.saveTide(table, csv)
            refreshTides()
            refreshBerths()
                refreshRailData()
        }

    fun deleteTide(id: Long, done: () -> Unit) = changePortData("Tábua de marés excluída.", done) {
        repository.deleteTide(id)
        refreshTides()
    }

    fun saveBerth(berth: Berth, editing: Boolean, done: () -> Unit) = changePortData("Berço salvo.", done) {
        require(!isMockMode || editing || allBerths.none { it.id.equals(berth.id, true) }) { "Código de berço já cadastrado." }
        val order = if (editing) berth.displayOrder else (allBerths.maxOfOrNull { it.displayOrder } ?: 0) + 1
        repository.addOrUpdateBerth(berth.copy(displayOrder = order), editing)
        refreshBerths()
                refreshRailData()
    }

    fun deleteBerth(id: String, done: () -> Unit) = changePortData("Berço excluído.", done) {
        repository.deleteBerth(id)
        refreshBerths()
                refreshRailData()
    }

    fun saveVessel(vessel: RegisteredVessel, editing: Boolean, done: () -> Unit) =
        changePortData("Navio salvo.", done) {
            require(Regex("IMO-[0-9]{7}").matches(vessel.imoCode)) { "Informe o código no formato IMO-xxxxxxx." }
            require(editing || vessels.none { it.imoCode.equals(vessel.imoCode, true) }) { "IMO já cadastrado." }
            repository.saveVessel(vessel, editing)
            vessels = repository.getVessels().sortedByDescending { it.imoCode == vessel.imoCode }
            refreshBerths()
                refreshRailData()
        }

    fun deleteVessel(imo: String, done: () -> Unit) = changePortData("Navio excluído.", done) {
        repository.deleteVessel(imo)
        // DELETE confirmado: uma falha posterior de leitura não invalida a exclusão.
        vessels = vessels.filterNot { it.imoCode == imo }
    }

    fun saveCargo(cargo: PortCargoCatalogItem, editing: Boolean, done: () -> Unit) =
        changePortData("Carga salva.", done) {
            require(Regex("CRG-[0-9]{2}").matches(cargo.code)) { "Informe o código no formato CRG-xx." }
            require(editing || cargos.none { it.code.equals(cargo.code, true) }) { "Código de carga já cadastrado." }
            repository.saveCargo(cargo, editing)
            cargos = repository.getCargos()
        }

    fun deleteCargo(code: String, done: () -> Unit) = changePortData("Carga excluída.", done) {
        repository.deleteCargo(code)
        cargos = repository.getCargos()
    }

    private fun changePortData(message: String, done: () -> Unit = {}, operation: suspend () -> Unit) {
        if (isLoading || isSavingSchedule) return
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                operation()
                successMessage = message
                done()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                errorMessage = e.localizedMessage ?: "Falha ao atualizar os dados."
                if (!config.isMockMode) {
                    try {
                        refreshBerths()
                        refreshRailData()
                        refreshHighwayData()
                    } catch (refreshError: Exception) {
                        if (refreshError is kotlinx.coroutines.CancellationException) throw refreshError
                        isOnline = false
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    // Validação de Regras de Negócio (RN001 e RN002)
    fun requiresHighTide(shipName: String): Boolean {
        val raw = vessels.firstOrNull { it.shipName.equals(shipName, true) }?.maxDraftMeters
        val draft = raw?.let { Regex("[0-9]+(?:[.,][0-9]+)?").find(it)?.value?.replace(',', '.')?.toDoubleOrNull() }
        return draft == null || draft >= 13.5
    }
    fun validateMooring(berthId: String, startDay: Double, endDay: Double, ignoreScheduleId: Long? = null): String? {
        val name = allBerths.flatMap { it.schedules }.firstOrNull { it.id == ignoreScheduleId }?.shipName.orEmpty()
        return validateMooringForShip(berthId,startDay,endDay,ignoreScheduleId,name)
    }
    fun validateMooringForShip(berthId: String, startDay: Double, endDay: Double, ignoreScheduleId: Long?, shipName: String): String? {
        if (!startDay.isFinite() || !endDay.isFinite() || startDay < 1.0 || endDay > 30.0 || endDay <= startDay) {
            return "Janela inválida: A atracação deve estar entre os dias 1 e 30, e o fim (dia %.1f) deve ser maior que o início (dia %.1f).".format(endDay, startDay)
        }

        val berth = allBerths.firstOrNull { it.id == berthId }
            ?: return "Berço $berthId não encontrado."

        // RN001: Anti-sobreposição
        val conflict = berth.findConflictingShip(startDay, endDay, ignoreScheduleId)
        if (conflict != null) {
            return "RN001 — Conflito no berço %s: O navio '%s' já está ocupando o período de %.1f a %.1f.".format(
                berth.name, conflict.shipName, conflict.startDay, conflict.endDay
            )
        }

        // RN002: Bloqueio hidrodinâmico em dias de maré baixa
        val activeTide = activeTideTable
        if (activeTide != null && requiresHighTide(shipName)) {
            val lowDay = activeTide.findFirstLowTideDayInRange(startDay, endDay)
            if (lowDay != null) {
                return "RN002 — Bloqueio de Maré Baixa: No Dia %02d a maré está baixa na tábua '%s'. Proibido atracar ou permanecer nesta data.".format(
                    lowDay, activeTide.monthLabel
                )
            }
        }

        return null
    }

    private suspend fun refreshBerths() {
        allBerths = repository.getBerths()
        currentPage = currentPage.coerceIn(1, totalPages)
    }

    fun createLocalBerth(berth: Berth, onSuccess: () -> Unit) {
        if (!isMockMode || isLoading) return
        if (allBerths.any { it.id.equals(berth.id, ignoreCase = true) }) {
            errorMessage = "Já existe um berço com o código ${berth.id}."
            return
        }
        viewModelScope.launch {
            isLoading = true
            try {
                val lastOrder = allBerths.maxOfOrNull { it.displayOrder } ?: 0
                repository.addOrUpdateBerth(berth.copy(displayOrder = lastOrder + 1))
                refreshBerths()
                refreshRailData()
                selectedCategories.clear()
                searchQuery = berth.id
                currentPage = 1
                successMessage = "Berço ${berth.id} cadastrado."
                onSuccess()
            } catch (e: Exception) {
                errorMessage = "Falha ao cadastrar berço: ${e.localizedMessage}"
            } finally {
                isLoading = false
            }
        }
    }

    fun addOrUpdateShip(berthId: String, schedule: ShipSchedule, onSuccess: () -> Unit) {
        if (isLoading || isSavingSchedule) return
        if (protectCompletedSchedule(schedule.id)) return
        val validationError = validateMooringForShip(berthId, schedule.startDay, schedule.endDay, if (schedule.id > 0) schedule.id else null, schedule.shipName)
        if (validationError != null) {
            errorMessage = validationError
            return
        }

        viewModelScope.launch {
            isLoading = true
            try {
                repository.addOrUpdateShip(berthId, schedule)
                refreshBerths()
                refreshRailData()
                successMessage = "Navio '${schedule.shipName}' salvo com sucesso!"
                onSuccess()
            } catch (e: Exception) {
                errorMessage = "Falha ao salvar atracação: ${e.localizedMessage}"
            } finally {
                isLoading = false
            }
        }
    }

    fun moveOrResizeShip(
        scheduleId: Long,
        newStart: Double,
        newEnd: Double,
        targetBerthId: String? = null
    ): Boolean {
        if (isLoading || isSavingSchedule || protectCompletedSchedule(scheduleId)) return false
        // Encontra o berço atual
        val currentBerth = allBerths.firstOrNull { b -> b.schedules.any { it.id == scheduleId } }
            ?: return false
        val berthId = targetBerthId ?: currentBerth.id

        val validationError = validateMooring(berthId, newStart, newEnd, scheduleId)
        if (validationError != null) {
            errorMessage = validationError
            return false
        }

        isSavingSchedule = true
        viewModelScope.launch {
            try {
                repository.moveOrResizeShip(scheduleId, newStart, newEnd, targetBerthId)
                // Recarrega berths
                refreshBerths()
                refreshRailData()
                successMessage = "Janela atualizada: Dias %.1f a %.1f".format(newStart, newEnd)
            } catch (e: Exception) {
                errorMessage = "Erro ao mover navio: ${e.localizedMessage}"
            } finally {
                isSavingSchedule = false
            }
        }
        return true
    }

    fun deleteShip(scheduleId: Long, onSuccess: () -> Unit) {
        if (isLoading || isSavingSchedule || protectCompletedSchedule(scheduleId)) return
        viewModelScope.launch {
            isLoading = true
            try {
                repository.deleteShip(scheduleId)
                refreshBerths()
                refreshRailData()
                successMessage = "Atracação excluída com sucesso!"
                onSuccess()
            } catch (e: Exception) {
                errorMessage = "Erro ao excluir: ${e.localizedMessage}"
            } finally {
                isLoading = false
            }
        }
    }

    private fun protectCompletedSchedule(scheduleId: Long): Boolean {
        val completed = allBerths.any { berth -> berth.schedules.any { it.id == scheduleId && it.isCompleted } }
        if (completed) errorMessage = "Atracações concluídas são preservadas no histórico."
        return completed
    }

    // Configurações do Servidor REST (RF002)
    fun saveAndTestBackendUrl(url: String) {
        if (isTestingConnection || isLoading) return
        val parsed = url.trim().toHttpUrlOrNull()
        if (parsed == null || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            connectionTestResult = false to "Informe uma URL HTTP ou HTTPS válida."
            return
        }
        config.baseUrl = parsed.toString().removeSuffix("/")
        connectionTestResult = null
        isTestingConnection = true
        viewModelScope.launch {
            try {
                val connected = apiClient.checkConnection()
                isOnline = connected && !config.isMockMode
                connectionTestResult = connected to if (connected) {
                    "Endereço salvo. Conexão estabelecida com o LineupBackend (HTTP 200)."
                } else {
                    "Endereço salvo. Não foi possível conectar. Confira a URL e o servidor."
                }
                if (connected && !config.isMockMode) loadAllData()
            } finally {
                isTestingConnection = false
            }
        }
    }

    fun toggleMockMode(isMock: Boolean) {
        if (isLoading || isSavingSchedule) return
        config.isMockMode = isMock
        this.isMockMode = isMock
        loadAllData()
    }


    // ================= MÉTODOS MÓDULO FERROVIA (RF010 a RF016) =================
    private suspend fun refreshRailData() {
        railBranches = railRepository.getBranches()
        railAxesYards = railRepository.getAxesYards()
        locomotives = railRepository.getLocomotives()
        wagons = railRepository.getWagons()
        wagonAllocations = railRepository.getAllocations()
        railArrivals = railRepository.getArrivals()
        refreshPeraState()
    }

    fun openWagonsModal(locomotiveCode: String? = null) {
        selectedLocomotiveForWagons = locomotiveCode ?: locomotives.firstOrNull()?.locomotiveCode
        showWagonsModal = true
    }

    fun closeWagonsModal() {
        showWagonsModal = false
    }

    fun toggleRailBranchAmv(code: String, active: Boolean) = changePortData(
        if (active) "Chave AMV do ramal $code ativada." else "Chave AMV do ramal $code desativada."
    ) {
        railRepository.toggleBranchAmv(code, active)
        railBranches = railRepository.getBranches()
        refreshPeraState()
    }

    fun saveLocomotive(loco: LocomotiveRecord, editing: Boolean, done: () -> Unit) =
        changePortData("Locomotiva ${loco.locomotiveCode} salva.", done) {
            railRepository.saveLocomotive(loco, editing)
            refreshRailData()
        }

    fun deleteLocomotive(code: String, done: () -> Unit) =
        changePortData("Locomotiva $code excluída.", done) {
            railRepository.deleteLocomotive(code)
            refreshRailData()
        }

    fun saveWagon(wagon: WagonRecord, editing: Boolean = false, done: () -> Unit = {}) =
        changePortData("Vagão ${wagon.wagonCode} salvo.", done) {
            require(editing || wagons.none { it.wagonCode.equals(wagon.wagonCode, true) }) { "Código ABNT de vagão já cadastrado." }
            require(locomotives.any { it.locomotiveCode == wagon.locomotiveCode }) { "Selecione uma locomotiva cadastrada." }
            require(wagons.count { it.locomotiveCode == wagon.locomotiveCode &&
                it.wagonCode != wagon.wagonCode } < 140) { "RN010: máximo de 140 vagões por composição." }
            railRepository.saveWagon(wagon, editing)
            refreshRailData()
        }

    fun deleteWagon(wagonCode: String, done: () -> Unit = {}) =
        changePortData("Vagão $wagonCode removido.", done) {
            require(wagonAllocations.none { it.wagonCode == wagonCode }) { "Vagão alocado. Desaloque o vagão antes de excluir." }
            railRepository.deleteWagon(wagonCode)
            refreshRailData()
        }

    /** RN012: o vagão precisa existir, pertencer à locomotiva e ocupar uma posição livre na composição. */
    fun validateAllocation(allocation: WagonAllocation): String? {
        val wagon = wagons.firstOrNull { it.wagonCode.equals(allocation.wagonCode, ignoreCase = true) }
            ?: return "RN012: vagão ${allocation.wagonCode} não está cadastrado."
        if (wagon.locomotiveCode != allocation.locomotiveCode) {
            return "RN012: vagão ${wagon.wagonCode} pertence à locomotiva ${wagon.locomotiveCode}."
        }
        val others = wagonAllocations.filter { it.id != allocation.id && it.locomotiveCode == allocation.locomotiveCode }
        if (allocation.position !in 1..(others.size + 1) || others.size >= 140) {
            return "RN012: informe uma posição entre 1 e ${minOf(140, others.size + 1)}, sem lacunas."
        }
        if (others.any { it.wagonCode.equals(allocation.wagonCode, ignoreCase = true) }) {
            return "RN012: vagão ${allocation.wagonCode} já está alocado nesta composição."
        }
        return null
    }

    fun saveAllocation(allocation: WagonAllocation, editing: Boolean, done: () -> Unit) {
        validateAllocation(allocation)?.let { errorMessage = it; return }
        changePortData("Alocação #${"%03d".format(allocation.position)} salva.", done) {
            railRepository.saveAllocation(allocation, editing)
            wagonAllocations = railRepository.getAllocations()
        }
    }

    fun deleteAllocation(id: Long, done: () -> Unit) =
        changePortData("Alocação removida.", done) {
            railRepository.deleteAllocation(id)
            wagonAllocations = railRepository.getAllocations()
        }

    fun saveRailArrival(arrival: TrainArrivalRecord, editing: Boolean, done: () -> Unit) =
        changePortData("Janela ferroviária ${arrival.prefix} salva.", done) {
            require(arrival.wagonCount in 1..140 && arrival.lengthKm.isFinite() &&
                arrival.lengthKm > 0 && arrival.lengthKm <= 2.4) { "RN010: limite de 140 vagões e 2,4 km." }
            require(arrival.startHour in 0..23 && arrival.endHour in 1..24 &&
                arrival.endMinutes > arrival.startMinutes) { "Janela horária inválida." }
            require(arrival.startMinute in 0..59 && arrival.endMinute in 0..59 && (arrival.endHour != 24 || arrival.endMinute == 0)) { "Minutos inválidos." }
            require(editing || arrival.endMinutes - arrival.startMinutes == 240) { "RN011: nova chegada deve durar exatamente quatro horas." }
            RailDates.parse(arrival.date)
            railRepository.saveArrival(arrival, editing)
            railArrivals = railRepository.getArrivals()
            refreshPeraState()
        }

    fun deleteRailArrival(id: Long, done: () -> Unit) =
        changePortData("Chegada ferroviária removida.", done) {
            railRepository.deleteArrival(id)
            railArrivals = railRepository.getArrivals()
            refreshPeraState()
        }

    fun saveBranchForecast(code: String, forecast: Int) = changePortData("Previsão diária salva.") {
        require(forecast >= 0) { "Informe uma previsão válida." }
        railRepository.saveBranchForecast(code, forecast)
        railBranches = railRepository.getBranches()
    }
    fun saveAxisStatus(code: String, status: String) = changePortData("Estado do eixo atualizado.") {
        railRepository.saveAxisStatus(code, status)
        railAxesYards = railRepository.getAxesYards()
        refreshPeraState()
    }
    fun updateTideDay(day: Int, high: Boolean) = changePortData("Condição do dia atualizada.") {
        val table = requireNotNull(activeTideTable)
        repository.updateTideDay(table, day, high)
        refreshTides(); refreshBerths()
        if (!high && allBerths.any { b -> b.schedules.any { requiresHighTide(it.shipName) && it.startDay < day+1 && it.endDay > day } })
            successMessage = "Maré atualizada. RN002: revise as atracações já existentes neste dia bloqueado."
    }
    fun saveHighwayLine(line: HighwayLine, editing: Boolean, done: () -> Unit) = changePortData("Doca salva.", done) {
        highwayRepository.saveLine(line, editing)
        refreshHighwayData()
    }
    fun deleteHighwayLine(number: Int, done: () -> Unit) = changePortData("Doca excluída.", done) {
        highwayRepository.deleteLine(number)
        refreshHighwayData()
    }

    fun clearMessages() {
        errorMessage = null
        successMessage = null
    }
}
