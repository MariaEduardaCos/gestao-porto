package br.edu.unirv.lineup.data.model

data class RailTerminalBranch(
    val code: String,
    val name: String,
    val location: String,
    val cargoType: String,
    val dailyCapacityWagons: Int,
    val amvCode: String,
    val amvActive: Boolean,
    val forecastCarsPerDay: Int = 0
)

data class RailAxisYard(
    val code: String,
    val name: String,
    val operatorName: String,
    val capacityDescription: String,
    val status: String,
    val isActive: Boolean = true
)

data class LocomotiveRecord(
    val locomotiveCode: String,
    val prefix: String,
    val model: String,
    val gauge: String = "1,60 m (Larga)",
    val powerHp: Int,
    val operatorName: String,
    val corridor: String
)

data class WagonRecord(
    val wagonCode: String,
    val locomotiveCode: String,
    val wagonType: String,
    val product: String,
    val capacityTons: Double,
    val origin: String,
    val destination: String,
    val isReverseLogistics: Boolean = false
)

data class WagonAllocation(
    val id: Long,
    val position: Int,
    val wagonCode: String,
    val locomotiveCode: String,
    val locomotiveLabel: String,
    val product: String,
    val weightTons: Double,
    val destinationHopper: String
)

data class TrainArrivalRecord(
    val id: Long,
    val prefix: String,
    val locomotiveCode: String,
    val locomotiveModel: String,
    val operatorName: String,
    val trunkAxis: String,
    val date: String,
    val startHour: Int,
    val endHour: Int,
    val cargoProduct: String,
    val wagonCount: Int,
    val totalTonnage: Int,
    val lengthKm: Double,
    val destinationHopper: String,
    val branchCode: String,
    val startMinute: Int = 0,
    val endMinute: Int = 0,
    val operationStatus: String = "",
    val arrivalCode: String = ""
) {
    val startMinutes: Int get() = startHour * 60 + startMinute
    val endMinutes: Int get() = endHour * 60 + endMinute

    fun statusAtHour(selectedHour: Int): String = when {
        operationStatus.isNotBlank() -> operationStatus
        selectedHour * 60 >= endMinutes -> "Concluída / Escoada"
        isOccupyingAt(selectedHour) -> "Ocupando a Pera (Em Operação)"
        selectedHour >= (startHour - 3).coerceAtLeast(0) -> "Em Aproximação (Descendo a Serra)"
        else -> "Programada"
    }

    fun isOccupyingAt(selectedHour: Int): Boolean = selectedHour * 60 >= startMinutes && selectedHour * 60 < endMinutes

    fun isApproachingAt(selectedHour: Int): Boolean =
        selectedHour * 60 >= (startMinutes - 180).coerceAtLeast(0) && selectedHour * 60 < startMinutes

    fun formattedWindow(): String = "%02d:%02d às %02d:%02d".format(startHour, startMinute, endHour, endMinute)

}

data class PeraStateResponse(
    val date: String,
    val hour: Int,
    val activeTrains: List<TrainArrivalRecord>,
    val branches: List<RailTerminalBranch>,
    val dailySchedule: List<TrainArrivalRecord> = activeTrains
)

/** Mantém posições contíguas ao inserir, mover e remover vagões. */
object RailAllocationOrder {
    fun compact(allocations: List<WagonAllocation>): List<WagonAllocation> =
        allocations.groupBy { it.locomotiveCode }.toSortedMap().values.flatMap { group ->
            group.sortedBy { it.position }.mapIndexed { index, value -> value.copy(position = index + 1) }
        }

    fun place(allocations: List<WagonAllocation>, allocation: WagonAllocation): List<WagonAllocation> {
        val remaining = allocations.filterNot { it.id == allocation.id || it.wagonCode == allocation.wagonCode }
        val train = remaining.filter { it.locomotiveCode == allocation.locomotiveCode }
            .sortedBy { it.position }.toMutableList()
        require(train.size < 140) { "RN010: máximo de 140 vagões por composição." }
        require(allocation.position in 1..(train.size + 1)) { "RN012: posição fora da sequência." }
        train.add(allocation.position - 1, allocation)
        return compact(remaining.filterNot { it.locomotiveCode == allocation.locomotiveCode } + train.mapIndexed { i, a ->
            a.copy(position = i + 1)
        })
    }
}
