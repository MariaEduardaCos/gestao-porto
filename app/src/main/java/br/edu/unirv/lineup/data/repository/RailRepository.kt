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
        else apiClient.deleteLocomotive(code)
    }

    suspend fun getWagons(): List<WagonRecord> =
        read(apiClient::fetchWagons) { MockRailData.getWagons(context) }

    suspend fun saveWagon(wagon: WagonRecord, editing: Boolean) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.saveWagon(context, wagon)
        else apiClient.saveWagon(wagon, editing)
    }

    suspend fun deleteWagon(wagonCode: String) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.deleteWagon(context, wagonCode)
        else apiClient.deleteWagon(wagonCode)
    }

    suspend fun getAllocations(): List<WagonAllocation> =
        read(apiClient::fetchAllocations) { MockRailData.getAllocations(context) }

    suspend fun saveAllocation(allocation: WagonAllocation, editing: Boolean) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.saveAllocation(context, allocation)
        else apiClient.saveAllocation(allocation, editing)
    }

    suspend fun deleteAllocation(id: Long) = withContext(Dispatchers.IO) {
        if (config.isMockMode) MockRailData.deleteAllocation(context, id)
        else apiClient.deleteAllocation(id)
    }

    /** RN011: GET /api/rail/pera/state?date=&hour= com fallback de filtro em memória. */
    suspend fun getPeraState(date: String, hour: Int): PeraStateResponse =
        read({ apiClient.fetchPeraState(date, hour) }) {
            PeraStateResponse(
                date = date,
                hour = hour,
                activeTrains = MockRailData.getArrivals(context).filter { it.date == date && it.isOccupyingAt(hour) },
                branches = MockRailData.getBranches(context)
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
