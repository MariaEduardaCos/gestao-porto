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

class BackendApiClient(private val config: BackendConfig) {

    private val gson = Gson()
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
                .url("${config.baseUrl}/api/port/tides/active")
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
            .url("${config.baseUrl}/api/port/berths")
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
            if (editing) portRequest("PUT", "$resource/$id", value)
            else portRequest("POST", resource, value)
        }

    suspend fun deleteCatalogItem(resource: String, id: String) = withContext(Dispatchers.IO) {
        portRequest("DELETE", "$resource/$id")
    }

    private fun portRequest(method: String, path: String, payload: Any? = null): String {
        val body = payload?.let { gson.toJson(it).toRequestBody(jsonMediaType) }
        val request = Request.Builder().url("${config.baseUrl}/api/port/$path").method(method, body).build()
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
            .url("${config.baseUrl}/api/port/schedules")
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
            .url("${config.baseUrl}/api/port/schedules/$scheduleId")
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
            .url("${config.baseUrl}/api/port/schedules/$scheduleId/window")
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
        val request = Request.Builder().url("${config.baseUrl}/api/rail/$path").method(method, body).build()
        return client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            check(response.isSuccessful) { "HTTP ${response.code}: ${content.ifBlank { response.message }}" }
            content
        }
    }

    suspend fun fetchPeraState(date: String, hour: Int): PeraStateResponse = withContext(Dispatchers.IO) {
        gson.fromJson(railRequest("GET", "pera/state?date=$date&hour=$hour"), PeraStateResponse::class.java)
    }

    suspend fun fetchRailBranches(): List<RailTerminalBranch> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<RailTerminalBranch>>() {}.type
        gson.fromJson(railRequest("GET", "branches"), type)
    }

    suspend fun toggleRailBranchAmv(code: String, active: Boolean) = withContext(Dispatchers.IO) {
        railRequest("PATCH", "branches/$code/amv?active=$active", emptyMap<String, String>())
    }

    suspend fun fetchAxesAndYards(): List<RailAxisYard> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<RailAxisYard>>() {}.type
        gson.fromJson(railRequest("GET", "axes-yards"), type)
    }

    suspend fun fetchLocomotives(): List<LocomotiveRecord> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<LocomotiveRecord>>() {}.type
        gson.fromJson(railRequest("GET", "locomotives"), type)
    }

    suspend fun saveLocomotive(loco: LocomotiveRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        if (editing) railRequest("PUT", "locomotives/${loco.locomotiveCode}", loco)
        else railRequest("POST", "locomotives", loco)
    }

    suspend fun deleteLocomotive(code: String) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "locomotives/$code")
    }

    suspend fun fetchWagons(): List<WagonRecord> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<WagonRecord>>() {}.type
        gson.fromJson(railRequest("GET", "wagons"), type)
    }

    suspend fun saveWagon(wagon: WagonRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        if (editing) railRequest("PUT", "wagons/${wagon.wagonCode}", wagon)
        else railRequest("POST", "wagons", wagon)
    }

    suspend fun deleteWagon(wagonCode: String) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "wagons/$wagonCode")
    }

    suspend fun fetchAllocations(): List<WagonAllocation> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<WagonAllocation>>() {}.type
        gson.fromJson(railRequest("GET", "allocations"), type)
    }

    suspend fun saveAllocation(allocation: WagonAllocation, editing: Boolean) = withContext(Dispatchers.IO) {
        if (editing) railRequest("PUT", "allocations/${allocation.id}", allocation)
        else railRequest("POST", "allocations", allocation)
    }

    suspend fun deleteAllocation(id: Long) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "allocations/$id")
    }

    suspend fun fetchRailArrivals(): List<TrainArrivalRecord> = withContext(Dispatchers.IO) {
        val type = object : TypeToken<List<TrainArrivalRecord>>() {}.type
        gson.fromJson(railRequest("GET", "arrivals"), type)
    }

    suspend fun saveRailArrival(arrival: TrainArrivalRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        if (editing) railRequest("PUT", "arrivals/${arrival.id}", arrival)
        else railRequest("POST", "arrivals", arrival)
    }

    suspend fun deleteRailArrival(id: Long) = withContext(Dispatchers.IO) {
        railRequest("DELETE", "arrivals/$id")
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
        val request = Request.Builder().url("${config.baseUrl}/api/highway/$path").method(method, body).build()
        return client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            check(response.isSuccessful) { "HTTP ${response.code}: ${content.ifBlank { response.message }}" }
            content
        }
    }

    private inline fun <reified T> parse(json: String): T = gson.fromJson(json, object : TypeToken<T>() {}.type)

    suspend fun fetchHighwayLines(): List<HighwayLine> = withContext(Dispatchers.IO) {
        parse<List<HighwayLine>>(highwayRequest("GET", "lines?includeTrucks=true"))
    }

    suspend fun fetchHighwaySectors(): List<HighwaySector> = withContext(Dispatchers.IO) {
        parse<List<HighwaySector>>(highwayRequest("GET", "sectors"))
    }

    suspend fun fetchHighwayTrucks(): List<RegisteredTruck> = withContext(Dispatchers.IO) {
        parse<List<RegisteredTruck>>(highwayRequest("GET", "trucks"))
    }

    suspend fun fetchHighwayCargos(): List<HighwayCargoItem> = withContext(Dispatchers.IO) {
        parse<List<HighwayCargoItem>>(highwayRequest("GET", "cargos"))
    }

    suspend fun saveHighwaySchedule(schedule: TruckSchedule): TruckSchedule = withContext(Dispatchers.IO) {
        val json = if (schedule.id > 0L) highwayRequest("PUT", "schedules/${schedule.id}", schedule)
        else highwayRequest("POST", "schedules", schedule)
        if (json.isBlank()) schedule else gson.fromJson(json, TruckSchedule::class.java)
    }

    suspend fun deleteHighwaySchedule(truckId: Long) = withContext(Dispatchers.IO) {
        highwayRequest("DELETE", "schedules/$truckId")
        Unit
    }

    suspend fun saveHighwayTruck(truck: RegisteredTruck, editing: Boolean) = withContext(Dispatchers.IO) {
        if (editing) highwayRequest("PUT", "trucks/${truck.truckCode}", truck) else highwayRequest("POST", "trucks", truck)
        Unit
    }

    suspend fun deleteHighwayTruck(truckCode: String): Int = withContext(Dispatchers.IO) {
        highwayRequest("DELETE", "trucks/$truckCode")
        0
    }

    suspend fun saveHighwayCargo(cargo: HighwayCargoItem, editing: Boolean) = withContext(Dispatchers.IO) {
        if (editing) highwayRequest("PUT", "cargos/${cargo.cargoCode}", cargo) else highwayRequest("POST", "cargos", cargo)
        Unit
    }

    suspend fun deleteHighwayCargo(cargoCode: String) = withContext(Dispatchers.IO) {
        highwayRequest("DELETE", "cargos/$cargoCode")
        Unit
    }
}
