package br.edu.unirv.lineup.data.local

import android.content.Context
import br.edu.unirv.lineup.data.model.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object MockRailData {
    private val gson = Gson()
    private const val PREFS_NAME = "rail_mock_data"

    private var inMemoryBranches: MutableList<RailTerminalBranch>? = null
    private var inMemoryAxesYards: MutableList<RailAxisYard>? = null
    private var inMemoryLocomotives: MutableList<LocomotiveRecord>? = null
    private var inMemoryWagons: MutableList<WagonRecord>? = null
    private var inMemoryAllocations: MutableList<WagonAllocation>? = null
    private var inMemoryArrivals: MutableList<TrainArrivalRecord>? = null

    private var nextAllocationId = 100L
    private var nextArrivalId = 100L

    fun getBranches(context: Context? = null): List<RailTerminalBranch> {
        inMemoryBranches?.let { return it }
        val loaded = context?.let { loadJson<List<RailTerminalBranch>>(it, "branches", object : TypeToken<List<RailTerminalBranch>>() {}) }
            ?: defaultBranches()
        inMemoryBranches = loaded.toMutableList()
        return inMemoryBranches!!
    }

    fun toggleBranchAmv(context: Context?, code: String, active: Boolean): RailTerminalBranch? {
        val list = getBranches(context).toMutableList()
        val idx = list.indexOfFirst { it.code.equals(code, ignoreCase = true) }
        if (idx < 0) return null
        val updated = list[idx].copy(amvActive = active)
        list[idx] = updated
        inMemoryBranches = list
        context?.let { saveJson(it, "branches", list) }
        return updated
    }

    fun getAxesYards(context: Context? = null): List<RailAxisYard> {
        inMemoryAxesYards?.let { return it }
        inMemoryAxesYards = (context?.let { loadJson<List<RailAxisYard>>(it, "axes", object : TypeToken<List<RailAxisYard>>() {}) } ?: defaultAxesYards()).toMutableList()
        return inMemoryAxesYards!!
    }

    fun getLocomotives(context: Context? = null): List<LocomotiveRecord> {
        inMemoryLocomotives?.let { return it }
        val loaded = context?.let { loadJson<List<LocomotiveRecord>>(it, "locomotives", object : TypeToken<List<LocomotiveRecord>>() {}) }
            ?: defaultLocomotives()
        inMemoryLocomotives = loaded.toMutableList()
        return inMemoryLocomotives!!
    }

    fun saveLocomotive(context: Context?, loco: LocomotiveRecord, editing: Boolean) {
        val list = getLocomotives(context).toMutableList()
        val idx = list.indexOfFirst { it.locomotiveCode.equals(loco.locomotiveCode, ignoreCase = true) }
        if (editing && idx >= 0) {
            list[idx] = loco
        } else {
            require(idx < 0) { "Locomotiva ${loco.locomotiveCode} já está cadastrada." }
            list.add(loco)
        }
        inMemoryLocomotives = list
        context?.let { saveJson(it, "locomotives", list) }
    }

    fun deleteLocomotive(context: Context?, code: String) {
        val list = getLocomotives(context).toMutableList()
        list.removeAll { it.locomotiveCode.equals(code, ignoreCase = true) }
        inMemoryLocomotives = list

        val wagons = getWagons(context).toMutableList()
        wagons.removeAll { it.locomotiveCode.equals(code, ignoreCase = true) }
        inMemoryWagons = wagons

        val allocs = getAllocations(context).toMutableList()
        allocs.removeAll { it.locomotiveCode.equals(code, ignoreCase = true) }
        inMemoryAllocations = allocs

        context?.let {
            saveJson(it, "locomotives", list)
            saveJson(it, "wagons", wagons)
            saveJson(it, "allocations", allocs)
        }
    }

    fun getWagons(context: Context? = null): List<WagonRecord> {
        inMemoryWagons?.let { return it }
        val loaded = context?.let { loadJson<List<WagonRecord>>(it, "wagons", object : TypeToken<List<WagonRecord>>() {}) }
            ?: defaultWagons()
        inMemoryWagons = loaded.toMutableList()
        return inMemoryWagons!!
    }

    @Synchronized
    fun saveWagon(context: Context?, wagon: WagonRecord, editing: Boolean = false) {
        val locomotive = getLocomotives(context).firstOrNull { it.locomotiveCode == wagon.locomotiveCode }
            ?: throw IllegalArgumentException("Locomotiva não cadastrada.")
        val wagons = getWagons(context).filterNot { it.wagonCode == wagon.wagonCode }
        require(wagons.count { it.locomotiveCode == wagon.locomotiveCode } < 140) {
            "RN010: máximo de 140 vagões por composição."
        }
        require(editing || getWagons(context).none { it.wagonCode == wagon.wagonCode }) { "Código ABNT de vagão já cadastrado." }
        val previous = getWagons(context).firstOrNull { it.wagonCode == wagon.wagonCode }
        require(previous == null || previous.locomotiveCode == wagon.locomotiveCode || getAllocations(context).none { it.wagonCode == wagon.wagonCode }) { "Desaloque o vagão antes de trocar a locomotiva." }
        inMemoryWagons = (wagons + wagon).toMutableList()
        context?.let { saveJson(it, "wagons", inMemoryWagons.orEmpty()) }

    }

    @Synchronized
    fun deleteWagon(context: Context?, wagonCode: String) {
        require(getAllocations(context).none { it.wagonCode == wagonCode }) { "Vagão alocado. Desaloque antes de excluir." }
        inMemoryWagons = getWagons(context).filterNot { it.wagonCode == wagonCode }.toMutableList()
        persistAllocations(context, getAllocations(context).filterNot { it.wagonCode == wagonCode })
        context?.let { saveJson(it, "wagons", inMemoryWagons.orEmpty()) }
    }

    @Synchronized
    fun getAllocations(context: Context? = null): List<WagonAllocation> {
        inMemoryAllocations?.let { return it }
        val loaded = context?.let {
            loadJson<List<WagonAllocation>>(it, "allocations", object : TypeToken<List<WagonAllocation>>() {})
        } ?: defaultAllocations()
        nextAllocationId = maxOf(100L, (loaded.maxOfOrNull { it.id } ?: 0L) + 1L)
        val wagons = getWagons(context)
        val allocations = loaded.filter { a -> wagons.any { it.wagonCode == a.wagonCode } }
            .distinctBy { it.wagonCode }.map { a ->
                a.copy(locomotiveCode = wagons.first { it.wagonCode == a.wagonCode }.locomotiveCode)
            }.toMutableList()
        persistAllocations(context, allocations)
        return inMemoryAllocations!!
    }

    private fun persistAllocations(context: Context?, allocations: List<WagonAllocation>) {
        inMemoryAllocations = RailAllocationOrder.compact(allocations).toMutableList()
        context?.let { saveJson(it, "allocations", inMemoryAllocations.orEmpty()) }
    }

    @Synchronized
    fun saveAllocation(context: Context?, allocation: WagonAllocation) {
        val wagon = getWagons(context).firstOrNull { it.wagonCode == allocation.wagonCode }
            ?: throw IllegalArgumentException("Vagão não cadastrado.")
        require(wagon.locomotiveCode == allocation.locomotiveCode) { "RN012: locomotiva incompatível com o vagão." }
        val allocations = getAllocations(context)
        val previous = allocations.firstOrNull { it.wagonCode == allocation.wagonCode }
        val id = allocation.id.takeIf { it > 0 } ?: previous?.id ?: nextAllocationId++
        persistAllocations(context, RailAllocationOrder.place(allocations, allocation.copy(id = id)))
    }

    @Synchronized
    fun deleteAllocation(context: Context?, id: Long) {
        persistAllocations(context, getAllocations(context).filterNot { it.id == id })
    }

    fun getArrivals(context: Context? = null): List<TrainArrivalRecord> {
        inMemoryArrivals?.let { return it }
        val loaded = context?.let { loadJson<List<TrainArrivalRecord>>(it, "arrivals", object : TypeToken<List<TrainArrivalRecord>>() {}) }
            ?: defaultArrivals()
        nextArrivalId = maxOf(100L, (loaded.maxOfOrNull { it.id } ?: 0L) + 1L)
        inMemoryArrivals = loaded.map { it.copy(operationStatus = it.operationStatus.orEmpty(), arrivalCode = it.arrivalCode.orEmpty()) }.sortedBy { it.startMinutes }.toMutableList()
        return inMemoryArrivals!!
    }

    fun saveArrival(context: Context?, arrival: TrainArrivalRecord) {
        require(arrival.wagonCount in 1..140) { "RN010: Limite máximo de 140 vagões por supertrem." }
        require(arrival.lengthKm.isFinite() && arrival.lengthKm > 0 && arrival.lengthKm <= 2.4) { "RN010: Extensão máxima permitida é de 2,4 km." }
        require(arrival.endMinutes > arrival.startMinutes && arrival.startHour in 0..23 && arrival.endHour in 1..24) {
            "Janela horária inválida (00h às 24h)."
        }
        val list = getArrivals(context).toMutableList()
        require(arrival.id > 0 || arrival.endMinutes - arrival.startMinutes == 240) { "RN011: nova chegada deve durar quatro horas." }
        require(list.none { it.id != arrival.id && it.date == arrival.date && arrival.startMinutes < it.endMinutes && arrival.endMinutes > it.startMinutes }) { "RN011: colisão de chegadas." }
        val toSave = if (arrival.id <= 0L) arrival.copy(id = nextArrivalId++) else arrival
        val idx = list.indexOfFirst { it.id == toSave.id }
        if (idx >= 0) list[idx] = toSave else list.add(toSave)
        val sorted = list.sortedBy { it.startHour }.toMutableList()
        inMemoryArrivals = sorted
        context?.let { saveJson(it, "arrivals", sorted) }
    }

    fun deleteArrival(context: Context?, id: Long) {
        val list = getArrivals(context).toMutableList()
        list.removeAll { it.id == id }
        inMemoryArrivals = list
        context?.let { saveJson(it, "arrivals", list) }
    }

    fun saveBranchForecast(context: Context, code: String, forecast: Int) {
        inMemoryBranches = getBranches(context).map { if (it.code == code) it.copy(forecastCarsPerDay = forecast) else it }.toMutableList()
        saveJson(context, "branches", inMemoryBranches.orEmpty())
    }
    fun saveAxisStatus(context: Context, code: String, status: String) {
        inMemoryAxesYards = getAxesYards(context).map { if (it.code == code) it.copy(status = status, isActive = !status.contains("Interditado", true)) else it }.toMutableList()
        saveJson(context, "axes", inMemoryAxesYards.orEmpty())
    }

    private fun <T> loadJson(context: Context, key: String, typeToken: TypeToken<T>): T? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(key, null) ?: return null
        return try {
            gson.fromJson(raw, typeToken.type)
        } catch (_: Exception) {
            null
        }
    }

    private fun saveJson(context: Context, key: String, value: Any) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, gson.toJson(value))
            .apply()
    }

    private fun defaultBranches() = listOf(
        RailTerminalBranch("PATIO-CG", "Pátio de Manobra Campo Grande / Areais", "Outeirinhos", "Grãos", 320, "AMV-90", true),
        RailTerminalBranch("RAMAL-01", "Moega Subterrânea T39 — Corredor de Exportação", "Outeirinhos", "Grãos", 320, "AMV-12", true),
        RailTerminalBranch("RAMAL-02", "Moega Subterrânea TES / Cofco", "Outeirinhos", "Grãos", 320, "AMV-24", true),
        RailTerminalBranch("RAMAL-03", "Terminal Celulose Outeirinhos (T14/T15)", "Outeirinhos", "Celulose", 320, "AMV-41", true),
        RailTerminalBranch("RAMAL-04", "Terminal Fertilizantes Outeirinhos (T16/T17)", "Outeirinhos", "Fertilizantes", 320, "AMV-58", true),
        RailTerminalBranch("RAMAL-05", "Moega Açucareira Macuco / TEAG", "Macuco", "Açúcar VHP", 320, "AMV-73", true),
        RailTerminalBranch("PATIO-CZ", "Pátio Conceiçãozinha / TGG / TEG", "Margem Esquerda", "Grãos", 320, "AMV-115", true)
    )

    private fun defaultAxesYards() = listOf(
        RailAxisYard("EIXO-MRS-01", "Descida da Serra — Cremalheira Paranapiacaba", "MRS Logística", "2,4 km (24 AMVs)", "Operacional (Fluxo Contínuo)"),
        RailAxisYard("EIXO-RUMO-02", "Ramal Mairinque–Santos (Via Embu-Guaçu)", "Rumo Logística", "2,4 km (24 AMVs)", "Operacional (Fluxo Contínuo)"),
        RailAxisYard("PATIO-FIPS-CG", "Pátio de Triagem Campo Grande", "Consórcio FIPS", "2,4 km (24 AMVs)", "Ativo (Recebendo Supertrens)"),
        RailAxisYard("PATIO-FIPS-AR", "Pátio de Manobra Areais / Cubatão", "Consórcio FIPS", "2,4 km (24 AMVs)", "Ativo (Alimentando Pera)"),
        RailAxisYard("PATIO-FIPS-OT", "Anel da Pera Ferroviária de Outeirinhos", "Consórcio FIPS", "2,4 km (24 AMVs)", "Ativo (Circuito Principal)"),
        RailAxisYard("PATIO-FIPS-CZ", "Pátio Ferroviário Conceiçãozinha (Guarujá)", "Consórcio FIPS", "2,4 km (24 AMVs)", "Ativo (Margem Esquerda)")
    )

    private fun defaultLocomotives() = listOf(
        LocomotiveRecord("LOC-9042", "RUMO-MT-01", "Wabtec ES44ACi", "1,60 m (Larga)", 4500, "Rumo Logística", "Mairinque-Santos"),
        LocomotiveRecord("LOC-7710", "MRS-CR-02", "Stadler He 4/4 Cremalheira", "1,60 m (Cremalheira)", 6700, "MRS Logística", "Paranapiacaba"),
        LocomotiveRecord("LOC-8815", "RUMO-GO-03", "GE AC44i", "1,60 m (Larga)", 4400, "Rumo Logística", "Mairinque-Santos")
    )

    private fun defaultWagons() = listOf(
        WagonRecord("HPT-9042-001", "LOC-9042", "Hopper HPT", "Soja em Grãos (Exportação)", 105.0, "Terminal Rondonópolis (MT)", "Moega Subterrânea T39 — Outeirinhos (Santos)"),
        WagonRecord("HPT-9042-002", "LOC-9042", "Hopper HPT", "Soja em Grãos (Exportação)", 105.0, "Terminal Rondonópolis (MT)", "Moega Subterrânea T39 — Outeirinhos (Santos)"),
        WagonRecord("HPT-9042-003", "LOC-9042", "Hopper HPT", "Farelo de Soja Peletizado", 100.0, "Terminal Rondonópolis (MT)", "Moega Subterrânea TES / Cofco — Outeirinhos"),
        WagonRecord("HPT-9042-004", "LOC-9042", "Hopper HPT", "Milho Granel Exportação", 105.0, "Terminal Lucas do Rio Verde (MT)", "Moega Subterrânea T39 — Outeirinhos (Santos)"),
        WagonRecord("FHT-9042-006", "LOC-9042", "Graneleiro FHT", "Açúcar VHP Granel", 98.5, "Terminal Iturama / Fernandópolis (SP)", "Moega Açucareira Macuco / TEAG (Santos)"),
        WagonRecord("HPT-9042-007", "LOC-9042", "Hopper Reverso", "Cloreto de Potássio (Retorno Interior)", 102.0, "Terminal Fertilizantes T16/T17 — Outeirinhos", "Terminal Rondonópolis (MT) — Rumo", isReverseLogistics = true),
        WagonRecord("FHT-7710-001", "LOC-7710", "Graneleiro FHT", "Açúcar VHP Granel", 105.0, "Terminal Uberaba (MG)", "Moega T39"),
        WagonRecord("FBC-7710-003", "LOC-7710", "Plataforma Celulose", "Celulose Fibra Curta (Eucalipto)", 105.0, "Três Lagoas (MS)", "Terminal Celulose T14/T15"),
        WagonRecord("HPT-8815-001", "LOC-8815", "Hopper HPT", "Milho Granel Exportação", 105.0, "Rio Verde (GO)", "Moega T39"),
        WagonRecord("HPT-8815-004", "LOC-8815", "Hopper Reverso", "Fosfato Monoamônico (MAP - Retorno)", 105.0, "Terminal Fertilizantes T16/T17", "Rio Verde (GO)", isReverseLogistics = true)
    )

    private fun defaultAllocations() = listOf(
        WagonAllocation(1L, 1, "HPT-9042-001", "LOC-9042", "LOC-9042 (RUMO-MT-01)", "Soja em Grãos (Exportação)", 105.0, "Moega T39"),
        WagonAllocation(2L, 2, "HPT-9042-002", "LOC-9042", "LOC-9042 (RUMO-MT-01)", "Soja em Grãos (Exportação)", 105.0, "Moega T39"),
        WagonAllocation(3L, 3, "HPT-9042-003", "LOC-9042", "LOC-9042 (RUMO-MT-01)", "Farelo de Soja Peletizado", 105.0, "Moega T39"),
        WagonAllocation(4L, 1, "FHT-7710-001", "LOC-7710", "LOC-7710 (MRS-CR-02)", "Açúcar VHP Granel", 105.0, "Moega T39"),
        WagonAllocation(5L, 2, "FBC-7710-003", "LOC-7710", "LOC-7710 (MRS-CR-02)", "Celulose Fibra Curta (Eucalipto)", 105.0, "Moega T39"),
        WagonAllocation(6L, 1, "HPT-8815-001", "LOC-8815", "LOC-8815 (RUMO-GO-03)", "Milho Granel Exportação", 105.0, "Moega T39"),
        WagonAllocation(7L, 2, "HPT-8815-004", "LOC-8815", "LOC-8815 (RUMO-GO-03)", "Fosfato Monoamônico (MAP - Retorno)", 105.0, "Moega T39")
    )

    private fun defaultArrivals() = listOf(
        TrainArrivalRecord(1L, "RUMO-MT-0401", "LOC-9042", "Wabtec ES44ACi", "Rumo Logística", "Eixo Sul — Rumo (Mairinque-Santos / Embu-Guaçu)", "04/11/2026", 0, 4, "Soja em Grãos", 140, 14000, 2.4, "Moega Subterrânea T39 — Corredor de Exportação", "RAMAL-01"),
        TrainArrivalRecord(2L, "MRS-MG-0402", "LOC-7710", "Stadler He 4/4", "MRS Logística", "Eixo Norte — MRS (Paranapiacaba / Cremalheira-Aderência)", "04/11/2026", 4, 8, "Açúcar VHP & Farelo", 136, 13600, 2.3, "Moega Subterrânea TES / Cofco — Outeirinhos", "RAMAL-02"),
        TrainArrivalRecord(3L, "RUMO-GO-0403", "LOC-8815", "GE AC44i", "Rumo Logística", "Eixo Sul — Rumo (Mairinque-Santos / Embu-Guaçu)", "04/11/2026", 8, 12, "Milho Exportação", 140, 14200, 2.4, "Moega Açucareira Macuco / TEAG (Pera)", "RAMAL-05"),
        TrainArrivalRecord(4L, "MRS-SP-0404", "LOC-6520", "EMD SD70ACe", "MRS Logística", "Eixo Norte — MRS (Paranapiacaba / Cremalheira-Aderência)", "04/11/2026", 12, 16, "Celulose Fibra Curta", 136, 13600, 2.3, "Terminal Celulose Outeirinhos (T14/T15)", "RAMAL-03"),
        TrainArrivalRecord(5L, "RUMO-MT-0405", "LOC-9180", "Wabtec ES44ACi", "Rumo Logística", "Eixo Sul — Rumo (Mairinque-Santos / Embu-Guaçu)", "04/11/2026", 16, 20, "Soja & Farelo Granel", 136, 13600, 2.3, "Moega Subterrânea T39 — Outeirinhos (Pera)", "RAMAL-01"),
        TrainArrivalRecord(6L, "MRS-PL-0406", "LOC-7890", "Stadler He 4/4", "MRS Logística", "Eixo Norte — MRS (Paranapiacaba / Cremalheira-Aderência)", "04/11/2026", 20, 24, "Fertilizantes KCl / MAP", 136, 13600, 2.3, "Terminal Fertilizantes Outeirinhos (T16/T17)", "RAMAL-04")
    )
}
