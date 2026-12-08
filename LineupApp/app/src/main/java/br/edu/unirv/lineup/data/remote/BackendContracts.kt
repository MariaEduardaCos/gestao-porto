package br.edu.unirv.lineup.data.remote

import br.edu.unirv.lineup.data.model.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal object RailDates {
    private val display = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        .withResolverStyle(java.time.format.ResolverStyle.STRICT)

    fun parse(value: String): LocalDate =
        if ('/' in value) LocalDate.parse(value, display) else LocalDate.parse(value)

    fun iso(value: String): String = parse(value).toString()
    fun formatted(value: String): String = parse(value).format(display)
}

internal class RemoteIdentifiers {
    private val ids = mutableMapOf<String, MutableMap<String, Long>>()

    @Synchronized
    fun local(resource: String, remote: String): Long {
        val values = ids.getOrPut(resource) { linkedMapOf() }
        return values.getOrPut(remote) { values.size.toLong() + 1 }
    }

    @Synchronized
    fun remote(resource: String, local: Long): String =
        requireNotNull(ids[resource]?.entries?.firstOrNull { it.value == local }?.key) {
            "Registro remoto não encontrado. Atualize os dados antes de editar."
        }
}

internal fun numberIn(value: String): Double =
    Regex("""\d+(?:[.,]\d+)?""").find(value)?.value?.replace(',', '.')?.toDoubleOrNull() ?: 0.0

internal data class BranchDto(
    val code: String, val terminalName: String, val region: String,
    val hopperType: String, val mainCommodity: String, val capacityCarsPerDay: Int,
    val switchActive: Boolean, val loopAnglePosition: Double, val forecastCarsPerDay: Int = 0
) {
    fun model() = RailTerminalBranch(code, terminalName, region,
        "$hopperType • $mainCommodity", capacityCarsPerDay, code, switchActive, forecastCarsPerDay)
}

internal data class AxisDto(
    val code: String, val name: String, val categoryType: String,
    val concessionaire: String, val maxTrainLengthKm: String,
    val switchAmvCount: Int, val operationalStatus: String
) {
    fun model() = RailAxisYard(code, name, concessionaire,
        "$maxTrainLengthKm • $switchAmvCount AMVs", operationalStatus, !operationalStatus.contains("Interditado", true))
}

internal data class LocomotiveDto(
    val locomotiveCode: String, val modelPower: String, val operatorAxis: String, val prefix: String? = null
) {
    fun model(): LocomotiveRecord {
        val power = Regex("""([\d.,]+)\s*HP""", RegexOption.IGNORE_CASE).find(modelPower)
            ?.groupValues?.get(1)?.replace(".", "")?.replace(",", "")?.toIntOrNull() ?: 0
        return LocomotiveRecord(locomotiveCode,
            prefix ?: locomotiveCode.substringAfter('(', "").substringBefore(')'),
            modelPower.substringBefore('•').trim(),
            if (modelPower.contains("Cremalheira", true)) "1,60 m (Cremalheira)" else "1,60 m (Larga)",
            power, operatorAxis.substringBefore('(').trim(), operatorAxis)
    }

    companion object {
        fun from(value: LocomotiveRecord) = LocomotiveDto(value.locomotiveCode,
            "${value.model} • ${value.powerHp} HP", if (value.corridor.contains(value.operatorName, true)) value.corridor
            else "${value.operatorName} (${value.corridor})", value.prefix)
    }
}

internal data class WagonDto(
    val wagonCode: String, val locomotiveCode: String?, val product: String,
    val capacity: String, val originTerminal: String, val destinationTerminal: String
) {
    fun model() = WagonRecord(wagonCode, locomotiveCode.orEmpty(),
        capacity.substringAfter('(', "Hopper").substringBefore(')'), product,
        numberIn(capacity), originTerminal, destinationTerminal,
        product.contains("Retorno", true) || capacity.contains("Reverso", true))

    companion object {
        fun from(value: WagonRecord) = WagonDto(value.wagonCode, value.locomotiveCode,
            value.product, "${value.capacityTons} ton (${value.wagonType})", value.origin, value.destination)
    }
}

internal data class AllocationDto(
    val allocationId: String?, val locomotiveCode: String, val positionOrder: String,
    val wagonCode: String, val product: String, val capacity: String,
    val originTerminal: String, val destinationTerminal: String
) {
    fun model(ids: RemoteIdentifiers) = WagonAllocation(ids.local("allocations", requireNotNull(allocationId)),
        Regex("""\d+""").find(positionOrder)?.value?.toIntOrNull() ?: 1,
        wagonCode, locomotiveCode, locomotiveCode, product, numberIn(capacity), destinationTerminal)
}

internal data class ArrivalDto(
    val arrivalId: String?, val locomotiveCode: String, val operatorAxis: String,
    val dateFormatted: String, val startTime: String, val endTime: String,
    val product: String, val wagonSummary: String, val originTerminal: String,
    val destinationTerminal: String, val status: String
) {
    fun model(ids: RemoteIdentifiers): TrainArrivalRecord {
        val count = Regex("""\d+""").find(wagonSummary)?.value?.toIntOrNull() ?: 0
        val tons = Regex("""([\d.,]+)\s*t(?:\s|$)""").find(wagonSummary)?.groupValues?.get(1)
            ?.replace(".", "")?.replace(",", ".")?.toDoubleOrNull()?.toInt() ?: 0
        val length = Regex("""([\d.,]+)\s*km""").find(wagonSummary)?.groupValues?.get(1)
            ?.replace(",", ".")?.toDoubleOrNull() ?: (count / 140.0 * 2.4)
        val prefix = wagonSummary.substringAfter("Prefixo: ", "").ifBlank {
            Regex("\\(([A-Z]+-[A-Z]+-[0-9]+)\\)").find(locomotiveCode)?.groupValues?.get(1) ?: requireNotNull(arrivalId)
        }
        return TrainArrivalRecord(ids.local("arrivals", requireNotNull(arrivalId)),
            prefix, locomotiveCode.substringBefore(" •"), locomotiveCode.substringAfter(" • ", ""),
            operatorAxis, originTerminal,
            RailDates.formatted(dateFormatted), startTime.substringBefore(':').toInt(),
            if (endTime == "23:59") 24 else endTime.substringBefore(':').toInt(),
            product, count, tons, length, destinationTerminal, "",
            startTime.substringAfter(':').toInt(), if (endTime == "23:59") 0 else endTime.substringAfter(':').toInt(),
            status, requireNotNull(arrivalId))
    }

    companion object {
        fun from(value: TrainArrivalRecord, id: String?) = ArrivalDto(id, value.locomotiveCode,
            value.operatorName, RailDates.formatted(value.date),
            "%02d:%02d".format(value.startHour, value.startMinute),
            "%02d:%02d".format(value.endHour, value.endMinute),
            value.cargoProduct, "${value.wagonCount} vagões • ${value.totalTonnage} t • ${value.lengthKm} km • Prefixo: ${value.prefix}",
            value.trunkAxis, value.destinationHopper, value.statusAtHour(value.startHour))
    }
}

internal data class TrainSnapshotDto(
    val id: Long, val prefix: String, val trunkAxis: String, val trunkAxisTitle: String,
    val scheduledDate: String, val arrivalHour: Int, val departureHour: Int,
    val commodity: String, val wagonCount: Int, val tonnage: Int, val lengthKm: Double,
    val destinationTerminal: String, val occupyingPera: Boolean,
    val arrivalMinute: Int = 0, val departureMinute: Int = 0
) {
    fun model() = TrainArrivalRecord(id, prefix, "", "", trunkAxisTitle, trunkAxis,
        RailDates.formatted(scheduledDate), arrivalHour, departureHour, commodity,
        wagonCount, tonnage, lengthKm, destinationTerminal, "", arrivalMinute, departureMinute)
}

internal data class PeraDto(
    val date: String, val queryHour: Int, val dailySchedule: List<TrainSnapshotDto>
) {
    fun model(branches: List<RailTerminalBranch>): PeraStateResponse {
        val schedule = dailySchedule.map { it.model() }
        return PeraStateResponse(RailDates.formatted(date), queryHour,
            schedule.filter { it.isOccupyingAt(queryHour) }, branches, schedule)
    }
}

internal data class TruckDto(
    val truckCode: String, val plateAndFleet: String, val carrierName: String,
    val truckConfigType: String, val maxCapacityTons: Double,
    val defaultUnloadProduct: String, val defaultLoadProduct: String
) {
    fun model() = RegisteredTruck(truckCode, plateAndFleet.substringBefore('•').trim(),
        Regex("""#(\d+)""").find(plateAndFleet)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
        carrierName, truckConfigType, maxCapacityTons, defaultUnloadProduct, defaultLoadProduct)

    companion object {
        fun from(value: RegisteredTruck) = TruckDto(value.truckCode, value.title,
            value.carrier, value.configuration, value.pbtcTons, value.defaultUnloadCargo, value.defaultReturnCargo)
    }
}

internal data class HighwayCargoDto(
    val cargoCode: String, val productName: String, val operationDirection: String,
    val equipmentType: String, val defaultStayDuration: String
) {
    fun model(): HighwayCargoItem {
        val slots = Regex("""(\d+)\s*slots?""").find(defaultStayDuration)?.groupValues?.get(1)?.toIntOrNull()
            ?: throw IllegalArgumentException("Duração inválida da carga $cargoCode.")
        return HighwayCargoItem(cargoCode, productName,
            if (operationDirection.contains("Retorno", true) || operationDirection.contains("Carga /", true))
                HighwayDirection.RETURN else HighwayDirection.UNLOAD, equipmentType, slots)
    }

    companion object {
        fun from(value: HighwayCargoItem) = HighwayCargoDto(value.cargoCode, value.name,
            value.direction.label, value.equipment,
            "${QuarterHour.duration(value.dwellSlots)} (${value.dwellSlots} slots de 15m)")
    }
}

internal data class SectorDto(
    val sectorCode: String, val sectorName: String, val accessHighway: String,
    val vehicleProfile: String, val gateCount: Int, val operationalStatus: String
) {
    fun model(firstLine: Int, lastLine: Int) = HighwaySector(sectorCode, sectorName,
        if (sectorCode == "ECO-01") "$accessHighway • SP-160 Km 64" else accessHighway,
        firstLine, lastLine, if (sectorCode == "ECO-01") "Liberação 45 min antes da janela • $gateCount gates" else "$vehicleProfile • $gateCount gates",
        operationalStatus, sectorCode == "ECO-01")
}

internal data class TruckScheduleDto(
    val truckId: String?, val lineNumber: Int, val plateAndFleet: String,
    val carrierName: String, val unloadingProduct: String, val loadingProduct: String,
    val tonnage: Double, val startSlot: Int, val endSlot: Int
) {
    fun model(ids: RemoteIdentifiers, fleet: List<RegisteredTruck>): TruckSchedule {
        require(startSlot in 0 until QuarterHour.SLOTS_PER_MONTH &&
            endSlot in (startSlot + 1)..QuarterHour.SLOTS_PER_MONTH) { "Janela remota inválida." }
        val plate = plateAndFleet.substringBefore('•').trim()
        val truck = fleet.firstOrNull { it.plate.equals(plate, true) }
        val day = startSlot / QuarterHour.SLOTS_PER_DAY + 1
        return TruckSchedule(ids.local("highwaySchedules", requireNotNull(truckId)),
            QuarterHour.lineCode(lineNumber), truck?.truckCode.orEmpty(), plate,
            Regex("""#(\d+)""").find(plateAndFleet)?.groupValues?.get(1)?.toIntOrNull() ?: 0,
            day, startSlot % QuarterHour.SLOTS_PER_DAY,
            endSlot - (day - 1) * QuarterHour.SLOTS_PER_DAY,
            unloadingProduct, loadingProduct, tonnage, carrierName)
    }

    companion object {
        fun from(value: TruckSchedule, id: String?, carrier: String) = TruckScheduleDto(id,
            value.lineCode.removePrefix("LINHA-").toInt(), value.label, carrier,
            value.unloadCargo, value.returnCargo.ifBlank { "Vazio" }, value.pbtcTons,
            value.absoluteStartSlot, value.absoluteEndSlot)
    }
}

internal data class HighwayLineDto(
    val lineNumber: Int, val lineCode: String, val sectorName: String,
    val cargoProfile: String, val trucks: List<TruckScheduleDto>
) {
    fun model(ids: RemoteIdentifiers, fleet: List<RegisteredTruck>, sectors: List<HighwaySector>) =
        HighwayLine(QuarterHour.lineCode(lineNumber), lineNumber,
            sectors.firstOrNull { it.name == sectorName }?.code.orEmpty(),
            sectorName, cargoProfile, trucks.map { it.model(ids, fleet) })
}
