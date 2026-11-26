package br.edu.unirv.lineup.data.repository

import android.content.Context
import br.edu.unirv.lineup.data.local.MockRailData
import br.edu.unirv.lineup.data.model.*
import br.edu.unirv.lineup.data.remote.BackendApiClient
import br.edu.unirv.lineup.data.remote.BackendConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class RailRepository(
    private val context: Context,
    private val config: BackendConfig,
    private val apiClient: BackendApiClient
) {
    private suspend fun <T> read(remote: suspend () -> T, local: () -> T): T =
        withContext(Dispatchers.IO) {
            if (!config.isMockMode) {
                try {
                    return@withContext remote()
                } catch (_: java.io.IOException) {
                    apiClient.lastReadUsedFallback = true
                    // Fallback offline
                }
            }
            local()
        }

    suspend fun getBranches(): List<RailTerminalBranch> =
        read(apiClient::fetchRailBranches) { MockRailData.getBranches(context) }

    suspend fun toggleBranchAmv(code: String, active: Boolean) = withContext(Dispatchers.IO) {
        if (config.isMockMode) {
            MockRailData.toggleBranchAmv(context, code, active)
        } else {
            apiClient.toggleRailBranchAmv(code, active)
        }
    }

    suspend fun getAxesYards(): List<RailAxisYard> =
        read(apiClient::fetchAxesAndYards) { MockRailData.getAxesYards() }

    suspend fun getLocomotives(): List<LocomotiveRecord> =
        read(apiClient::fetchLocomotives) { MockRailData.getLocomotives(context) }

    suspend fun saveLocomotive(loco: LocomotiveRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.saveLocomotive(context, loco, editing)
        else apiClient.saveLocomotive(loco, editing)
    }

    suspend fun deleteLocomotive(code: String) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.deleteLocomotive(context, code)
        else {
            val allocations = apiClient.fetchAllocations()
            val remaining = allocations.filterNot { it.locomotiveCode == code }
            synchronizeAllocations(allocations, remaining)
            apiClient.fetchRailArrivals().filter { it.locomotiveCode == code }
                .forEach { apiClient.deleteRailArrival(it.id) }
            apiClient.deleteLocomotive(code)
        }
    }

    suspend fun getWagons(): List<WagonRecord> =
        read(apiClient::fetchWagons) { MockRailData.getWagons(context) }

    suspend fun saveWagon(wagon: WagonRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.saveWagon(context, wagon)
        else {
            val before = apiClient.fetchAllocations()
            val previous = before.firstOrNull { it.wagonCode == wagon.wagonCode }
            val position = if (previous?.locomotiveCode == wagon.locomotiveCode) previous.position
                else before.count { it.locomotiveCode == wagon.locomotiveCode } + 1
            val allocation = WagonAllocation(previous?.id ?: 0L, position, wagon.wagonCode,
                wagon.locomotiveCode, wagon.locomotiveCode, wagon.product, wagon.capacityTons, wagon.destination)
            val desired = RailAllocationOrder.place(before, allocation)
            apiClient.saveWagon(wagon, editing)
            synchronizeAllocations(before, desired)
        }
    }

    suspend fun deleteWagon(wagonCode: String) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.deleteWagon(context, wagonCode)
        else {
            val before = apiClient.fetchAllocations()
            synchronizeAllocations(before, RailAllocationOrder.compact(before.filterNot { it.wagonCode == wagonCode }))
            apiClient.deleteWagon(wagonCode)
        }
    }

    suspend fun getAllocations(): List<WagonAllocation> =
        read(apiClient::fetchAllocations) { MockRailData.getAllocations(context) }

    suspend fun saveAllocation(allocation: WagonAllocation, editing: Boolean) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.saveAllocation(context, allocation)
        else {
            val before = apiClient.fetchAllocations()
            synchronizeAllocations(before, RailAllocationOrder.place(before, allocation))
        }
    }

    suspend fun deleteAllocation(id: Long) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.deleteAllocation(context, id)
        else {
            val before = apiClient.fetchAllocations()
            synchronizeAllocations(before, RailAllocationOrder.compact(before.filterNot { it.id == id }))
        }
    }

    private suspend fun synchronizeAllocations(before: List<WagonAllocation>, after: List<WagonAllocation>) {
        before.filter { old -> after.none { it.id == old.id } }.forEach { apiClient.deleteAllocation(it.id) }
        after.filter { it !in before }.forEach { apiClient.saveAllocation(it, it.id > 0) }
    }

    /** RN011: GET /api/rail/pera/state?date=&hour= com fallback de filtro em memória. */
    suspend fun getPeraState(date: String, hour: Int): PeraStateResponse =
        read({ apiClient.fetchPeraState(date, hour) }) {
            PeraStateResponse(
                date = date,
                hour = hour,
                activeTrains = MockRailData.getArrivals(context).filter { it.date == date && it.isOccupyingAt(hour) },
                branches = MockRailData.getBranches(context),
                dailySchedule = MockRailData.getArrivals(context).filter { it.date == date }
            )
        }

    suspend fun getArrivals(): List<TrainArrivalRecord> =
        read(apiClient::fetchRailArrivals) { MockRailData.getArrivals(context) }

    suspend fun saveArrival(arrival: TrainArrivalRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.saveArrival(context, arrival)
        else apiClient.saveRailArrival(arrival, editing)
    }

    suspend fun deleteArrival(id: Long) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.deleteArrival(context, id)
        else apiClient.deleteRailArrival(id)
    }
}
