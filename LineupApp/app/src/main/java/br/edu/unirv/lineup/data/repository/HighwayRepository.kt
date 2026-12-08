package br.edu.unirv.lineup.data.repository

import android.content.Context
import br.edu.unirv.lineup.data.local.MockHighwayData
import br.edu.unirv.lineup.data.model.HighwayCargoItem
import br.edu.unirv.lineup.data.model.HighwayLine
import br.edu.unirv.lineup.data.model.HighwaySector
import br.edu.unirv.lineup.data.model.RegisteredTruck
import br.edu.unirv.lineup.data.model.TruckSchedule
import br.edu.unirv.lineup.data.remote.BackendApiClient
import br.edu.unirv.lineup.data.remote.BackendConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Fonte única dos dados rodoviários (RF017 a RF022).
 *
 * Leituras: REST quando o modo local está desligado; em falha de rede (IOException, inclusive
 * timeout) cai para a contingência local sem derrubar o app (RN025 / RNF008).
 * Escritas: vão para a fonte ativa. Erros HTTP (400/404/409/500) sobem como exceção com a
 * mensagem do servidor e são exibidos pelo ViewModel em Snackbar (RNF007).
 * Tudo roda em Dispatchers.IO (RNF002).
 */
class HighwayRepository(
    private val context: Context,
    private val config: BackendConfig,
    private val api: BackendApiClient
) {
    private suspend fun <T> read(remote: suspend () -> T, local: () -> T): T = withContext(Dispatchers.IO) {
        if (!config.isMockMode) {
            try {
                return@withContext remote()
            } catch (_: IOException) {
                api.lastReadUsedFallback = true
                // Sem rede: segue com a contingência local.
            }
        }
        local()
    }

    private suspend fun <T> write(remote: suspend () -> T, local: () -> T): T = withContext(Dispatchers.IO) {
        if (config.isMockMode) local() else remote()
    }

    suspend fun getLines(): List<HighwayLine> = read(api::fetchHighwayLines) { MockHighwayData.getLines(context) }
    suspend fun getSectors(): List<HighwaySector> = read(api::fetchHighwaySectors) { MockHighwayData.sectors }
    suspend fun getTrucks(): List<RegisteredTruck> = read(api::fetchHighwayTrucks) { MockHighwayData.getTrucks(context) }
    suspend fun getCargos(): List<HighwayCargoItem> = read(api::fetchHighwayCargos) { MockHighwayData.getCargos(context) }

    suspend fun saveLine(line: HighwayLine, editing: Boolean) = write({ api.saveHighwayLine(line, editing) }) { MockHighwayData.saveLine(context, line, editing) }
    suspend fun deleteLine(number: Int) = write({ api.deleteHighwayLine(number) }) { MockHighwayData.deleteLine(context, number) }

    suspend fun saveSchedule(schedule: TruckSchedule): TruckSchedule =
        write({ api.saveHighwaySchedule(schedule) }) { MockHighwayData.saveSchedule(context, schedule) }

    suspend fun deleteSchedule(id: Long) =
        write({ api.deleteHighwaySchedule(id) }) { MockHighwayData.deleteSchedule(context, id) }

    suspend fun saveTruck(truck: RegisteredTruck, editing: Boolean) =
        write({ api.saveHighwayTruck(truck, editing) }) { MockHighwayData.saveTruck(context, truck, editing) }

    suspend fun deleteTruck(truckCode: String) =
        write({ api.deleteHighwayTruck(truckCode) }) { MockHighwayData.deleteTruck(context, truckCode) }

    suspend fun saveCargo(cargo: HighwayCargoItem, editing: Boolean) =
        write({ api.saveHighwayCargo(cargo, editing) }) { MockHighwayData.saveCargo(context, cargo, editing) }

    suspend fun deleteCargo(cargoCode: String) =
        write({ api.deleteHighwayCargo(cargoCode) }) { MockHighwayData.deleteCargo(context, cargoCode) }
}
