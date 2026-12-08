package br.edu.unirv.lineup.data.remote

import br.edu.unirv.lineup.data.model.CargoDirection
import br.edu.unirv.lineup.data.model.HighwayCargoItem
import br.edu.unirv.lineup.data.model.HighwayLine
import br.edu.unirv.lineup.data.model.HighwaySector
import br.edu.unirv.lineup.data.model.RegisteredTruck
import br.edu.unirv.lineup.data.model.TruckSchedule
import br.edu.unirv.lineup.data.model.LocomotiveRecord
import br.edu.unirv.lineup.data.model.PeraStateResponse
import br.edu.unirv.lineup.data.model.PortCargoCatalogItem
import br.edu.unirv.lineup.data.model.RailAxisYard
import br.edu.unirv.lineup.data.model.RailTerminalBranch
import br.edu.unirv.lineup.data.model.RegisteredVessel
import br.edu.unirv.lineup.data.model.TideMeasurement
import br.edu.unirv.lineup.data.model.TrainArrivalRecord
import br.edu.unirv.lineup.data.model.WagonAllocation
import br.edu.unirv.lineup.data.model.WagonRecord
import br.edu.unirv.lineup.data.model.Berth
import br.edu.unirv.lineup.data.model.CargoCategory
import br.edu.unirv.lineup.data.model.ShipSchedule
import br.edu.unirv.lineup.data.model.TideTable
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class BackendApiClient internal constructor(private val baseUrl: () -> String) {
    constructor(config: BackendConfig) : this({ config.baseUrl })

    private val gson = Gson()
    private val remoteIds = RemoteIdentifiers()
    private var remoteFleet = emptyList<RegisteredTruck>()
    private var remoteSectors = emptyList<HighwaySector>()
    private var remoteWagons = emptyList<WagonRecord>()
    private var remoteLocomotives = emptyList<LocomotiveRecord>()
    var lastReadUsedFallback = false
        internal set
    private fun pathSegment(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        // RNF004: timeouts explícitos (5 s conexão / 10 s leitura e escrita)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun checkConnection(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("${baseUrl()}/api/port/tides/active")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun fetchAllBerths(): List<Berth> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${baseUrl()}/api/port/berths")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("Erro HTTP ${response.code}: ${response.message}")
            val body = response.body?.string() ?: throw Exception("Resposta vazia")
            val type = object : TypeToken<List<BerthResponseDto>>() {}.type
            val dtoList: List<BerthResponseDto> = gson.fromJson(body, type)

            dtoList.map { dto ->
                val cat = try {
                    CargoCategory.valueOf(dto.category)
                } catch (e: Exception) {
                    CargoCategory.SOLID_VEG
                }
                Berth(
                    id = dto.id,
                    name = dto.name,
                    sectorName = dto.sectorName ?: "Santos APS",
                    maxDraft = dto.maxDraft ?: "14.0m",
                    category = cat,
                    displayOrder = dto.displayOrder,
                    schedules = dto.schedules.map { sDto ->
                        ShipSchedule(
                            id = sDto.id,
                            shipName = sDto.shipName,
                            unloadingProduct = sDto.unloadingProduct ?: "Nenhum",
                            loadingProduct = sDto.loadingProduct ?: "Nenhum",
                            tonnage = sDto.tonnage,
                            startDay = sDto.startDay,
                            endDay = sDto.endDay,
                            stripeColorHex = sDto.stripeColorHex ?: ShipSchedule.colorForStatus(sDto.status),
                            status = sDto.status ?: "Programado"
                        )
                    }.toMutableList()
                )
            }
        }
    }

    suspend fun fetchTideTables(): List<TideTable> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<TideTableDto>>() {}.type
        gson.fromJson<List<TideTableDto>>(portRequest("GET", "tides/full"), type).map {
            TideTable(it.id, it.monthKey, it.monthLabel, it.sourceFileName, it.activeMonth)
                .withMeasurements(it.measurements.sortedBy { reading -> reading.fractionalDay })
        }
    }

    suspend fun activateTideTable(tideId: Long) = withContext(Dispatchers.IO) {
        portRequest("POST", "tides/$tideId/activate", emptyMap<String, String>())
    }

    suspend fun importTide(table: TideTable, csv: String) = withContext(Dispatchers.IO) {
        portRequest("POST", "tides/import-csv", mapOf(
            "monthKey" to table.monthKey,
            "monthLabel" to table.monthLabel,
            "fileName" to table.sourceFileName,
            "csvContent" to csv,
            "activate" to table.activeMonth
        ))
    }

    suspend fun fetchVessels(): List<RegisteredVessel> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<RegisteredVessel>>() {}.type
        gson.fromJson(portRequest("GET", "vessels"), type)
    }

    suspend fun fetchCargos(): List<PortCargoCatalogItem> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<CargoDto>>() {}.type
        gson.fromJson<List<CargoDto>>(portRequest("GET", "cargos"), type).map { dto ->
            val direction = when {
                dto.operationDirection.contains("Descarga", true) &&
                    dto.operationDirection.contains("Carga", true) &&
                    (dto.operationDirection.contains('&') ||
                        dto.operationDirection.contains(" e carga", true)) -> CargoDirection.BOTH
                dto.operationDirection.contains("Descarga", true) -> CargoDirection.UNLOAD
                else -> CargoDirection.LOAD
            }
            val rate = dto.averageRateTonsDay.takeIf { it.endsWith("t/dia") }
                ?.substringBefore(" ")?.replace(".", "")?.toIntOrNull()
            PortCargoCatalogItem(dto.productCode, dto.productName, dto.cargoProfile, direction,
                rate, dto.averageRateTonsDay.takeIf { rate == null })
        }
    }

    suspend fun saveCargo(cargo: PortCargoCatalogItem, editing: Boolean) = saveCatalogItem(
        "cargos", cargo.code, editing, CargoDto(cargo.code, cargo.name, cargo.direction.label,
            cargo.category, cargo.rateLabel)
    )

    suspend fun saveCatalogItem(resource: String, id: String, editing: Boolean, value: Any) =
        withContext(Dispatchers.IO) {
            if (editing) portRequest("PUT", "$resource/${pathSegment(id)}", value)
            else portRequest("POST", resource, value)
        }

    suspend fun deleteCatalogItem(resource: String, id: String) = withContext(Dispatchers.IO) {
        portRequest("DELETE", "$resource/${pathSegment(id)}")
    }

    suspend fun deleteVessel(imo: String) = deleteAndConfirm(
        delete = { deleteCatalogItem("vessels", imo) },
        stillExists = { fetchVessels().any { it.imoCode == imo } }
    )

    private fun portRequest(method: String, path: String, payload: Any? = null): String {
        val body = payload?.let { gson.toJson(it).toRequestBody(jsonMediaType) }
        val request = Request.Builder().url("${baseUrl()}/api/port/$path").method(method, body).build()
        return client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            check(response.isSuccessful) { "HTTP ${response.code}: ${content.ifBlank { response.message }}" }
            content
        }
    }

    suspend fun createShipSchedule(berthId: String, schedule: ShipSchedule): ShipSchedule = withContext(Dispatchers.IO) {
        val payload = mapOf(
            "berthId" to berthId,
            "shipName" to schedule.shipName,
            "unloadingProduct" to schedule.unloadingProduct,
            "loadingProduct" to schedule.loadingProduct,
            "tonnage" to schedule.tonnage,
            "startDay" to schedule.startDay,
            "endDay" to schedule.endDay,
            "stripeColorHex" to schedule.stripeColorHex,
            "status" to schedule.status
        )
        val body = gson.toJson(payload).toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url("${baseUrl()}/api/port/schedules")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errorMsg = response.body?.string() ?: response.message
                throw Exception("Falha ao salvar atracação (${response.code}): $errorMsg")
            }
            val resBody = response.body?.string() ?: throw Exception("Resposta vazia")
            gson.fromJson(resBody, ShipSchedule::class.java)
        }
    }

    suspend fun updateShipSchedule(scheduleId: Long, berthId: String, schedule: ShipSchedule): ShipSchedule = withContext(Dispatchers.IO) {
        val payload = mapOf(
            "berthId" to berthId,
            "shipName" to schedule.shipName,
            "unloadingProduct" to schedule.unloadingProduct,
            "loadingProduct" to schedule.loadingProduct,
            "tonnage" to schedule.tonnage,
            "startDay" to schedule.startDay,
            "endDay" to schedule.endDay,
            "stripeColorHex" to schedule.stripeColorHex,
            "status" to schedule.status
        )
        val body = gson.toJson(payload).toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url("${baseUrl()}/api/port/schedules/$scheduleId")
            .put(body)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errorMsg = response.body?.string() ?: response.message
                throw Exception("Falha ao atualizar atracação (${response.code}): $errorMsg")
            }
            val resBody = response.body?.string() ?: throw Exception("Resposta vazia")
            gson.fromJson(resBody, ShipSchedule::class.java)
        }
    }

    suspend fun moveOrResizeShip(scheduleId: Long, startDay: Double, endDay: Double, targetBerthId: String? = null): ShipSchedule = withContext(Dispatchers.IO) {
        val payload = mutableMapOf<String, Any>(
            "startDay" to startDay,
            "endDay" to endDay
        )
        if (targetBerthId != null) payload["targetBerthId"] = targetBerthId

        val body = gson.toJson(payload).toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url("${baseUrl()}/api/port/schedules/$scheduleId/window")
            .patch(body)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errorMsg = response.body?.string() ?: response.message
                throw Exception("Falha ao mover/redimensionar (${response.code}): $errorMsg")
            }
            val resBody = response.body?.string() ?: throw Exception("Resposta vazia")
            gson.fromJson(resBody, ShipSchedule::class.java)
        }
    }


    // ================= MÓDULO FERROVIA (RF010 a RF016) =================
    private fun railRequest(method: String, path: String, payload: Any? = null): String {
        val body = payload?.let { gson.toJson(it).toRequestBody(jsonMediaType) }
        val request = Request.Builder().url("${baseUrl()}/api/rail/$path").method(method, body).build()
        return client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            check(response.isSuccessful) { "HTTP ${response.code}: ${content.ifBlank { response.message }}" }
            content
        }
    }

    suspend fun fetchPeraState(date: String, hour: Int): PeraStateResponse = withContext(Dispatchers.IO) {
        val isoDate = RailDates.iso(date)
        gson.fromJson(railRequest("GET", "pera/state?date=$isoDate&hour=$hour"), PeraDto::class.java)
            .model(fetchRailBranches())
    }

    suspend fun fetchRailBranches(): List<RailTerminalBranch> = withContext(Dispatchers.IO) {
        parse<List<BranchDto>>(railRequest("GET", "branches")).map { it.model() }
    }

    suspend fun toggleRailBranchAmv(code: String, active: Boolean) = withContext(Dispatchers.IO) {
        railRequest("PATCH", "branches/${pathSegment(code)}/amv?active=$active", emptyMap<String, String>())
    }

    suspend fun fetchAxesAndYards(): List<RailAxisYard> = withContext(Dispatchers.IO) {
        parse<List<AxisDto>>(railRequest("GET", "axes-yards")).map { it.model() }
    }

    suspend fun saveBranchForecast(code: String, forecast: Int) = withContext(Dispatchers.IO) {
        val branch = parse<List<BranchDto>>(railRequest("GET", "branches")).first { it.code == code }
        railRequest("PUT", "branches/${pathSegment(code)}", branch.copy(forecastCarsPerDay = forecast))
    }

    suspend fun saveAxisStatus(code: String, status: String) = withContext(Dispatchers.IO) {
        val axis = parse<List<AxisDto>>(railRequest("GET", "axes-yards")).first { it.code == code }
        railRequest("PUT", "axes-yards/${pathSegment(code)}", axis.copy(operationalStatus = status))
    }

    suspend fun updateTideDay(id: Long, day: Int, high: Boolean) = withContext(Dispatchers.IO) {
        portRequest("PATCH", "tides/$id/day-status", mapOf("day" to day, "baseHeightMeters" to if (high) 1.5 else 0.3, "highTide" to high))
    }

    suspend fun saveHighwayLine(line: HighwayLine, editing: Boolean) = withContext(Dispatchers.IO) {
        highwayRequest(if (editing) "PUT" else "POST", if (editing) "lines/${line.number}" else "lines",
            mapOf("lineNumber" to line.number, "lineCode" to line.code, "sectorName" to line.sectorName,
                "cargoProfile" to line.cargoProfile, "sectorColorHex" to "#0284c7"))
    }

    suspend fun deleteHighwayLine(number: Int) = withContext(Dispatchers.IO) { highwayRequest("DELETE", "lines/$number") }

    suspend fun fetchLocomotives(): List<LocomotiveRecord> = withContext(Dispatchers.IO) {
        parse<List<LocomotiveDto>>(railRequest("GET", "locomotives")).map { it.model() }
            .also { remoteLocomotives = it }
    }

    suspend fun saveLocomotive(loco: LocomotiveRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        val payload = LocomotiveDto.from(loco)
        if (editing) railRequest("PUT", "locomotives/${pathSegment(loco.locomotiveCode)}", payload)
        else railRequest("POST", "locomotives", payload)
    }

    suspend fun deleteLocomotive(code: String) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "locomotives/${pathSegment(code)}")
    }

    suspend fun fetchWagons(): List<WagonRecord> = withContext(Dispatchers.IO) {
        parse<List<WagonDto>>(railRequest("GET", "wagons")).map { it.model() }.also { remoteWagons = it }
    }

    suspend fun saveWagon(wagon: WagonRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        val payload = WagonDto.from(wagon)
        if (editing) railRequest("PUT", "wagons/${pathSegment(wagon.wagonCode)}", payload)
        else railRequest("POST", "wagons", payload)
    }

    suspend fun deleteWagon(wagonCode: String) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "wagons/${pathSegment(wagonCode)}")
    }

    suspend fun fetchAllocations(): List<WagonAllocation> = withContext(Dispatchers.IO) {
        parse<List<AllocationDto>>(railRequest("GET", "allocations")).map { it.model(remoteIds) }
    }

    suspend fun saveAllocation(allocation: WagonAllocation, editing: Boolean) = withContext(Dispatchers.IO) {
        val id = if (editing) remoteIds.remote("allocations", allocation.id) else "ALC-${java.util.UUID.randomUUID()}"
        val wagon = remoteWagons.firstOrNull { it.wagonCode == allocation.wagonCode }
        val payload = AllocationDto(id, allocation.locomotiveCode, "Posição #%03d".format(allocation.position),
            allocation.wagonCode, allocation.product, "${allocation.weightTons} ton",
            wagon?.origin.orEmpty(), allocation.destinationHopper)
        if (editing) railRequest("PUT", "allocations/${pathSegment(requireNotNull(id))}", payload)
        else railRequest("POST", "allocations", payload)
    }

    suspend fun deleteAllocation(id: Long) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "allocations/${pathSegment(remoteIds.remote("allocations", id))}")
    }

    suspend fun fetchRailArrivals(): List<TrainArrivalRecord> = withContext(Dispatchers.IO) {
        parse<List<ArrivalDto>>(railRequest("GET", "arrivals")).map { dto ->
            val arrival = dto.model(remoteIds)
            val locomotive = remoteLocomotives.firstOrNull {
                it.locomotiveCode.substringBefore(" (") == arrival.locomotiveCode.substringBefore(" (")
            }
            arrival.copy(locomotiveCode = locomotive?.locomotiveCode ?: arrival.locomotiveCode,
                locomotiveModel = locomotive?.model ?: arrival.locomotiveModel)
        }
    }

    suspend fun saveRailArrival(arrival: TrainArrivalRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        val id = if (editing) remoteIds.remote("arrivals", arrival.id) else arrival.arrivalCode.takeIf { it.isNotBlank() }
        val payload = ArrivalDto.from(arrival, id)
        if (editing) railRequest("PUT", "arrivals/${pathSegment(requireNotNull(id))}", payload)
        else railRequest("POST", "arrivals", payload)
    }

    suspend fun deleteRailArrival(id: Long) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "arrivals/${pathSegment(remoteIds.remote("arrivals", id))}")
    }

    private data class BerthResponseDto(
        val id: String,
        val name: String,
        val sectorName: String?,
        val maxDraft: String?,
        val category: String,
        val displayOrder: Int,
        val schedules: List<ScheduleResponseDto> = emptyList()
    )

    private data class ScheduleResponseDto(
        val id: Long,
        val shipName: String,
        val unloadingProduct: String?,
        val loadingProduct: String?,
        val tonnage: Int,
        val startDay: Double,
        val endDay: Double,
        val stripeColorHex: String?,
        val status: String?
    )

    private data class TideTableDto(
        val id: Long,
        val monthKey: String,
        val monthLabel: String,
        val sourceFileName: String,
        val activeMonth: Boolean,
        val measurements: List<TideMeasurement>
    )

    private data class CargoDto(
        val productCode: String,
        val productName: String,
        val operationDirection: String,
        val cargoProfile: CargoCategory,
        val averageRateTonsDay: String
    )

    // ================= MÓDULO RODOVIA (RF017 a RF022) =================
    private fun highwayRequest(method: String, path: String, payload: Any? = null): String {
        val body = payload?.let { gson.toJson(it).toRequestBody(jsonMediaType) }
            ?: if (method == "GET" || method == "DELETE") null else "{}".toRequestBody(jsonMediaType)
        val request = Request.Builder().url("${baseUrl()}/api/highway/$path").method(method, body).build()
        return client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            check(response.isSuccessful) { "HTTP ${response.code}: ${content.ifBlank { response.message }}" }
            content
        }
    }

    private inline fun <reified T> parse(json: String): T = gson.fromJson(json, object : TypeToken<T>() {}.type)

    suspend fun fetchHighwayLines(): List<HighwayLine> = withContext(Dispatchers.IO) {
        parse<List<HighwayLineDto>>(highwayRequest("GET", "lines?includeTrucks=true"))
            .map { it.model(remoteIds, remoteFleet, remoteSectors) }
    }

    suspend fun fetchHighwaySectors(): List<HighwaySector> = withContext(Dispatchers.IO) {
        val sectors = parse<List<SectorDto>>(highwayRequest("GET", "sectors"))
        val lines = parse<List<HighwayLineDto>>(highwayRequest("GET", "lines?includeTrucks=false"))
        sectors.map { sector ->
            val numbers = lines.filter { it.sectorName == sector.sectorName }.map { it.lineNumber }
            sector.model(numbers.minOrNull() ?: 0, numbers.maxOrNull() ?: 0)
        }.also { remoteSectors = it }
    }

    suspend fun fetchHighwayTrucks(): List<RegisteredTruck> = withContext(Dispatchers.IO) {
        parse<List<TruckDto>>(highwayRequest("GET", "trucks")).map { it.model() }.also { remoteFleet = it }
    }

    suspend fun fetchHighwayCargos(): List<HighwayCargoItem> = withContext(Dispatchers.IO) {
        parse<List<HighwayCargoDto>>(highwayRequest("GET", "cargos")).map { it.model() }
    }

    suspend fun saveHighwaySchedule(schedule: TruckSchedule): TruckSchedule = withContext(Dispatchers.IO) {
        val id = if (schedule.id > 0L) remoteIds.remote("highwaySchedules", schedule.id) else null
        val carrier = remoteFleet.firstOrNull { it.truckCode == schedule.truckCode }?.carrier
            ?: schedule.carrierName
        require(carrier.isNotBlank()) { "Informe a transportadora do caminhão." }
        val payload = TruckScheduleDto.from(schedule, id, carrier)
        val json = if (id != null) highwayRequest("PUT", "schedules/${pathSegment(id)}", payload)
            else highwayRequest("POST", "schedules", payload)
        gson.fromJson(json, TruckScheduleDto::class.java).model(remoteIds, remoteFleet)
    }

    suspend fun deleteHighwaySchedule(truckId: Long) = withContext(Dispatchers.IO) {
        highwayRequest("DELETE", "schedules/${pathSegment(remoteIds.remote("highwaySchedules", truckId))}")
        Unit
    }

    suspend fun saveHighwayTruck(truck: RegisteredTruck, editing: Boolean) = withContext(Dispatchers.IO) {
        val payload = TruckDto.from(truck)
        if (editing) highwayRequest("PUT", "trucks/${pathSegment(truck.truckCode)}", payload)
        else highwayRequest("POST", "trucks", payload)
        Unit
    }

    suspend fun deleteHighwayTruck(truckCode: String): Int = withContext(Dispatchers.IO) {
        val truck = remoteFleet.firstOrNull { it.truckCode == truckCode }
            ?: throw IllegalArgumentException("Caminhão não encontrado. Atualize os dados.")
        val linked = fetchHighwayLines().flatMap { it.trucks }.filter { it.plate.equals(truck.plate, true) }
        linked.forEach { deleteHighwaySchedule(it.id) }
        highwayRequest("DELETE", "trucks/${pathSegment(truckCode)}")
        linked.size
    }

    suspend fun saveHighwayCargo(cargo: HighwayCargoItem, editing: Boolean) = withContext(Dispatchers.IO) {
        val payload = HighwayCargoDto.from(cargo)
        if (editing) highwayRequest("PUT", "cargos/${pathSegment(cargo.cargoCode)}", payload)
        else highwayRequest("POST", "cargos", payload)
        Unit
    }

    suspend fun deleteHighwayCargo(cargoCode: String) = withContext(Dispatchers.IO) {
        highwayRequest("DELETE", "cargos/${pathSegment(cargoCode)}")
        Unit
    }
}
