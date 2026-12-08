package br.edu.unirv.lineup.data.local

import android.content.Context
import br.edu.unirv.lineup.data.model.HighwayCargoItem
import br.edu.unirv.lineup.data.model.HighwayDirection
import br.edu.unirv.lineup.data.model.HighwayLine
import br.edu.unirv.lineup.data.model.HighwayRules
import br.edu.unirv.lineup.data.model.HighwaySector
import br.edu.unirv.lineup.data.model.QuarterHour
import br.edu.unirv.lineup.data.model.RegisteredTruck
import br.edu.unirv.lineup.data.model.TruckSchedule
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.random.Random

/**
 * Camada de contingência local do Módulo Rodoviário.
 *
 * - Os dados iniciais são gerados de forma determinística (semente fixa), então não precisam ser
 *   gravados: só o que o usuário altera vai para o SharedPreferences ("highway_mock_data").
 * - Todo acesso é sincronizado, pois o repositório chama esta camada a partir de Dispatchers.IO.
 * - As mesmas regras do servidor (RN016/RN017) são aplicadas aqui; violações lançam
 *   IllegalArgumentException com mensagem amigável, tratada pelo ViewModel (RN025).
 */
object MockHighwayData {
    private const val PREFS_NAME = "highway_mock_data"
    private const val KEY_CARGOS = "cargos"
    private const val KEY_TRUCKS = "trucks"
    private const val KEY_SCHEDULES = "schedules"
    private const val SEED = 20261104L

    private val gson = Gson()
    private val lock = Any()

    private var cargos: MutableList<HighwayCargoItem>? = null
    private var trucks: MutableList<RegisteredTruck>? = null
    private var schedules: MutableList<TruckSchedule>? = null
    private var nextScheduleId = 1L

    // ------------------------------------------------------------------ Setores
    val sectors: List<HighwaySector> = listOf(
        HighwaySector("SET-01", "Gates Outeirinhos (T39/TES)", "Via Anchieta", 1, 30, "30 docas/gates • Linhas 001-030"),
        HighwaySector("SET-02", "Saboó", "Via Anchieta / Av. Perimetral", 31, 60, "30 docas/gates • Linhas 031-060"),
        HighwaySector("SET-03", "Alemoa", "Rod. Cônego Domênico Rangoni", 61, 90, "30 docas/gates • Linhas 061-090"),
        HighwaySector("SET-04", "Macuco / Ponta da Praia", "Av. Perimetral Portuária", 91, 120, "30 docas/gates • Linhas 091-120"),
        HighwaySector("SET-05", "Outeirinhos Celulose", "Via Anchieta / Av. Perimetral", 121, 150, "30 docas/gates • Linhas 121-150"),
        HighwaySector("SET-06", "Margem Esquerda (Guarujá)", "Rod. Cônego Domênico Rangoni (SP-055)", 151, 180, "30 docas/gates • Linhas 151-180"),
        HighwaySector(
            "ECO-01", "Ecopátio Regulador Cubatão / Imigrantes", "Rod. dos Imigrantes (SP-160)", 0, 0,
            "Pátio regulador de triagem • libera caminhões para as 180 docas", isRegulatorYard = true
        )
    )

    private val sectorProfiles = mapOf(
        "SET-01" to "Grãos & Farelo (Rodotrem 74t)",
        "SET-02" to "Açúcar & Grãos (Bitrem 57t)",
        "SET-03" to "Farelo & Fertilizantes (Bitrem 57t)",
        "SET-04" to "Grãos & Açúcar (Rodotrem 74t)",
        "SET-05" to "Celulose & Fardos (Bitrem 57t)",
        "SET-06" to "Grãos, Café & Farelo (Rodotrem 74t)"
    )

    /** Cargas de descarga mais prováveis em cada setor (códigos do catálogo). */
    private val sectorUnloadPool = mapOf(
        "SET-01" to listOf("RCG-01", "RCG-02", "RCG-03"),
        "SET-02" to listOf("RCG-04", "RCG-02"),
        "SET-03" to listOf("RCG-03", "RCG-01"),
        "SET-04" to listOf("RCG-01", "RCG-04", "RCG-02"),
        "SET-05" to listOf("RCG-05", "RCG-07"),
        "SET-06" to listOf("RCG-01", "RCG-02", "RCG-06")
    )

    fun sectorOf(lineNumber: Int): HighwaySector = sectors.first { it.containsLine(lineNumber) }

    // ------------------------------------------------------------------ Cargas (RF021)
    fun getCargos(context: Context?): List<HighwayCargoItem> = synchronized(lock) { cargosLocked(context).toList() }

    fun saveCargo(context: Context?, cargo: HighwayCargoItem, editing: Boolean) = synchronized(lock) {
        require(cargo.dwellSlots in 1..QuarterHour.SLOTS_PER_DAY) { "RN018: dwell time deve ter de 1 a 96 slots." }
        val list = cargosLocked(context)
        val idx = list.indexOfFirst { it.cargoCode.equals(cargo.cargoCode, ignoreCase = true) }
        if (editing) {
            require(idx >= 0) { "Carga ${cargo.cargoCode} não encontrada." }
            list[idx] = cargo
        } else {
            require(idx < 0) { "Já existe uma carga com o código ${cargo.cargoCode}." }
            list.add(cargo)
        }
        persist(context, KEY_CARGOS, list)
    }

    fun deleteCargo(context: Context?, cargoCode: String) = synchronized(lock) {
        val list = cargosLocked(context)
        require(list.removeAll { it.cargoCode.equals(cargoCode, ignoreCase = true) }) { "Carga $cargoCode não encontrada." }
        persist(context, KEY_CARGOS, list)
    }

    // ------------------------------------------------------------------ Caminhões (RF020)
    fun getTrucks(context: Context?): List<RegisteredTruck> = synchronized(lock) { trucksLocked(context).toList() }

    fun saveTruck(context: Context?, truck: RegisteredTruck, editing: Boolean) = synchronized(lock) {
        require(RegisteredTruck.isValidPlate(truck.plate)) { "RN019: placa ${truck.plate} fora do padrão Mercosul (ABC-1D23)." }
        val list = trucksLocked(context)
        val idx = list.indexOfFirst { it.truckCode.equals(truck.truckCode, ignoreCase = true) }
        require(list.none { it.truckCode != truck.truckCode && it.plate.equals(truck.plate, ignoreCase = true) }) {
            "Placa ${truck.plate} já cadastrada para outro veículo."
        }
        if (editing) {
            require(idx >= 0) { "Caminhão ${truck.truckCode} não encontrado." }
            list[idx] = truck
            // RN024: mantém os agendamentos coerentes com o cadastro atualizado.
            val all = schedulesLocked(context)
            var changed = false
            all.replaceAll {
                if (it.truckCode == truck.truckCode) {
                    changed = true
                    it.copy(plate = truck.plate, fleetNumber = truck.fleetNumber, pbtcTons = truck.pbtcTons)
                } else it
            }
            if (changed) persist(context, KEY_SCHEDULES, all)
        } else {
            require(idx < 0) { "Já existe um caminhão com o código ${truck.truckCode}." }
            list.add(truck)
        }
        persist(context, KEY_TRUCKS, list)
    }

    /** RN024: excluir o caminhão remove também seus agendamentos no Gantt. Retorna quantos foram removidos. */
    fun deleteTruck(context: Context?, truckCode: String): Int = synchronized(lock) {
        val list = trucksLocked(context)
        require(list.removeAll { it.truckCode.equals(truckCode, ignoreCase = true) }) { "Caminhão $truckCode não encontrado." }
        val all = schedulesLocked(context)
        val before = all.size
        all.removeAll { it.truckCode.equals(truckCode, ignoreCase = true) }
        persist(context, KEY_TRUCKS, list)
        if (all.size != before) persist(context, KEY_SCHEDULES, all)
        before - all.size
    }

    // ------------------------------------------------------------------ Docas + agendamentos (RF017/RF018/RF022)
    fun getLines(context: Context?): List<HighwayLine> = synchronized(lock) {
        val byLine = schedulesLocked(context).groupBy { it.lineCode }
        val overrides = load<List<HighwayLine>>(context, "lines").orEmpty().associateBy { it.number }
        val deleted = load<List<Int>>(context, "deletedLines").orEmpty().toSet()
        ((1..QuarterHour.TOTAL_LINES).toSet() + overrides.keys).filterNot { it in deleted }.sorted().map { n ->
            (overrides[n] ?: lineTemplate(n, emptyList())).copy(trucks = byLine[QuarterHour.lineCode(n)].orEmpty())
        }
    }

    fun saveLine(context: Context, line: HighwayLine, editing: Boolean) = synchronized(lock) {
        require(editing || getLines(context).none { it.number == line.number }) { "Número de doca já cadastrado." }
        val lines = load<List<HighwayLine>>(context, "lines").orEmpty().filterNot { it.number == line.number } + line.copy(trucks = emptyList())
        persist(context, "lines", lines)
        persist(context, "deletedLines", load<List<Int>>(context, "deletedLines").orEmpty().filterNot { it == line.number })
    }
    fun deleteLine(context: Context, number: Int) = synchronized(lock) {
        persist(context, "deletedLines", load<List<Int>>(context, "deletedLines").orEmpty() + number)
        val all = schedulesLocked(context); all.removeAll { it.lineCode == QuarterHour.lineCode(number) }; persist(context, KEY_SCHEDULES, all)
    }

    fun getSchedules(context: Context?): List<TruckSchedule> = synchronized(lock) { schedulesLocked(context).toList() }

    fun saveSchedule(context: Context?, schedule: TruckSchedule): TruckSchedule = synchronized(lock) {
        val all = schedulesLocked(context)
        val number = schedule.lineCode.removePrefix("LINHA-").toIntOrNull()
        val line = getLines(context).firstOrNull { it.number == number }
        HighwayRules.validate(schedule, line)?.let { throw IllegalArgumentException(it) }
        require(trucksLocked(context).any { it.truckCode == schedule.truckCode }) { "Caminhão ${schedule.truckCode} não cadastrado." }

        val saved = if (schedule.id <= 0L) schedule.copy(id = nextScheduleId++) else schedule
        val idx = all.indexOfFirst { it.id == saved.id }
        if (idx >= 0) all[idx] = saved else all.add(saved)
        persist(context, KEY_SCHEDULES, all)
        saved
    }

    fun deleteSchedule(context: Context?, id: Long) = synchronized(lock) {
        val all = schedulesLocked(context)
        require(all.removeAll { it.id == id }) { "Agendamento #$id não encontrado." }
        persist(context, KEY_SCHEDULES, all)
    }

    /** Usado pelos testes unitários para partir sempre do estado semeado. */
    fun resetToSeed() = synchronized(lock) {
        cargos = null; trucks = null; schedules = null; nextScheduleId = 1L
    }

    // ------------------------------------------------------------------ Internos
    private fun lineTemplate(number: Int, trucks: List<TruckSchedule>): HighwayLine {
        val sector = sectorOf(number)
        return HighwayLine(
            code = QuarterHour.lineCode(number),
            number = number,
            sectorCode = sector.code,
            sectorName = sector.name,
            cargoProfile = sectorProfiles.getValue(sector.code),
            trucks = trucks
        )
    }

    private fun cargosLocked(context: Context?): MutableList<HighwayCargoItem> =
        cargos ?: (load<List<HighwayCargoItem>>(context, KEY_CARGOS) ?: defaultCargos()).toMutableList().also { cargos = it }

    private fun trucksLocked(context: Context?): MutableList<RegisteredTruck> =
        trucks ?: (load<List<RegisteredTruck>>(context, KEY_TRUCKS) ?: defaultTrucks()).toMutableList().also { trucks = it }

    private fun schedulesLocked(context: Context?): MutableList<TruckSchedule> {
        schedules?.let { return it }
        val loaded = (load<List<TruckSchedule>>(context, KEY_SCHEDULES)
            ?: seedSchedules(cargosLocked(context), trucksLocked(context))).toMutableList()
        nextScheduleId = (loaded.maxOfOrNull { it.id } ?: 0L) + 1
        schedules = loaded
        return loaded
    }

    private inline fun <reified T> load(context: Context?, key: String): T? = try {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.getString(key, null)
            ?.let { gson.fromJson<T>(it, object : TypeToken<T>() {}.type) }
    } catch (_: Exception) {
        null // JSON corrompido: volta aos dados semeados em vez de derrubar o app (RN025)
    }

    private fun persist(context: Context?, key: String, value: Any) {
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()?.putString(key, gson.toJson(value))?.apply()
    }

    private fun defaultCargos() = listOf(
        HighwayCargoItem("RCG-01", "Soja em Grãos (Exportação)", HighwayDirection.UNLOAD, "Tombador", 12),
        HighwayCargoItem("RCG-02", "Milho Granel Exportação", HighwayDirection.UNLOAD, "Tombador", 12),
        HighwayCargoItem("RCG-03", "Farelo de Soja Peletizado", HighwayDirection.UNLOAD, "Moega", 10),
        HighwayCargoItem("RCG-04", "Açúcar VHP Granel", HighwayDirection.UNLOAD, "Tombador", 14),
        HighwayCargoItem("RCG-05", "Celulose Fibra Curta (Fardos)", HighwayDirection.UNLOAD, "Guindaste", 16),
        HighwayCargoItem("RCG-06", "Café em Sacas (Exportação)", HighwayDirection.UNLOAD, "Guindaste", 10),
        HighwayCargoItem("RCG-07", "Algodão em Pluma (Fardos)", HighwayDirection.UNLOAD, "Guindaste", 12),
        HighwayCargoItem("RCG-08", "Fertilizante KCl (Retorno)", HighwayDirection.RETURN, "Moega", 8),
        HighwayCargoItem("RCG-09", "Fosfato MAP (Retorno)", HighwayDirection.RETURN, "Moega", 8),
        HighwayCargoItem("RCG-10", "Ureia Granulada (Retorno)", HighwayDirection.RETURN, "Moega", 8),
        HighwayCargoItem("RCG-11", "Enxofre Granulado (Retorno)", HighwayDirection.RETURN, "Moega", 6)
    )

    private fun defaultTrucks(): List<RegisteredTruck> {
        val rnd = Random(SEED)
        val carriers = listOf(
            "Expresso Anchieta-Imigrantes", "Rodosul Graneleiros", "TransCerrado Logística",
            "Rota do Café Transportes", "Baixada Santista Cargas", "Ecovias Frotas Agro"
        )
        val configs = listOf("Rodotrem" to 74.0, "Bitrem" to 57.0, "Vanderléia" to 48.5, "Carreta LS" to 41.5)
        val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val used = mutableSetOf("KLM-7N45")
        return (0 until 30).map { i ->
            val fleet = 101 + i
            val plate = if (fleet == 108) "KLM-7N45" else generateSequence {
                buildString {
                    repeat(3) { append(letters[rnd.nextInt(letters.length)]) }
                    append('-'); append(rnd.nextInt(10)); append(letters[rnd.nextInt(letters.length)])
                    append("%02d".format(rnd.nextInt(100)))
                }
            }.first { used.add(it) }
            val (config, pbtc) = if (fleet == 108) configs[0] else configs[i % configs.size]
            RegisteredTruck(
                truckCode = "TRK-%03d".format(i + 1),
                plate = plate,
                fleetNumber = fleet,
                carrier = if (fleet == 108) carriers[0] else carriers[i % carriers.size],
                configuration = config,
                pbtcTons = pbtc,
                defaultUnloadCargo = listOf("Soja em Grãos (Exportação)", "Milho Granel Exportação", "Açúcar VHP Granel")[i % 3],
                defaultReturnCargo = listOf("Fertilizante KCl (Retorno)", "Fosfato MAP (Retorno)", "")[i % 3]
            )
        }
    }

    /**
     * Gera ~3.500 agendamentos (dias 1..30, 180 docas) sem colisões de slot (RN017).
     * Distribuição por doca/dia: 45% nenhum, 45% um, 10% dois caminhões.
     */
    private fun seedSchedules(cargos: List<HighwayCargoItem>, trucks: List<RegisteredTruck>): List<TruckSchedule> {
        val rnd = Random(SEED)
        val byCode = cargos.associateBy { it.cargoCode }
        val returns = cargos.filter { it.direction == HighwayDirection.RETURN }
        val result = ArrayList<TruckSchedule>(4000)
        var id = 1L
        for (n in 1..QuarterHour.TOTAL_LINES) {
            val code = QuarterHour.lineCode(n)
            val pool = sectorUnloadPool.getValue(sectorOf(n).code).mapNotNull { byCode[it] }
            for (day in 1..QuarterHour.DAYS_PER_MONTH) {
                val roll = rnd.nextInt(100)
                val count = when { roll < 45 -> 0; roll < 90 -> 1; else -> 2 }
                val dayRows = ArrayList<TruckSchedule>(2)
                repeat(count) {
                    val unload = pool[rnd.nextInt(pool.size)]
                    val ret = if (rnd.nextBoolean()) returns[rnd.nextInt(returns.size)] else null
                    val duration = unload.dwellSlots + (ret?.dwellSlots ?: 0)
                    val truck = trucks[rnd.nextInt(trucks.size)]
                    repeat(6) attempt@{
                        val start = rnd.nextInt(0, QuarterHour.SLOTS_PER_DAY - duration + 1)
                        val end = start + duration
                        if (dayRows.any { it.overlaps(day, start, end) }) return@attempt
                        dayRows += TruckSchedule(
                            id = id++, lineCode = code, truckCode = truck.truckCode, plate = truck.plate,
                            fleetNumber = truck.fleetNumber, dayNumber = day, startSlot = start, endSlot = end,
                            unloadCargo = unload.name, returnCargo = ret?.name.orEmpty(), pbtcTons = truck.pbtcTons
                        )
                        return@repeat
                    }
                }
                result += dayRows
            }
        }
        return result
    }
}
