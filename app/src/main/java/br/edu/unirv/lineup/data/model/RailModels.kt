package br.edu.unirv.lineup.data.model

data class RailTerminalBranch(
    val code: String,
    val name: String,
    val location: String,
    val cargoType: String,
    val dailyCapacityWagons: Int,
    val amvCode: String,
    val amvActive: Boolean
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
    val branchCode: String
) {
    fun statusAtHour(selectedHour: Int): String = when {
        selectedHour >= endHour -> "Concluída / Escoada"
        selectedHour in startHour until endHour -> "Ocupando a Pera (Em Operação)"
        selectedHour >= (startHour - 3).coerceAtLeast(0) -> "Em Aproximação (Descendo a Serra)"
        else -> "Programada"
    }

    fun isOccupyingAt(selectedHour: Int): Boolean = selectedHour in startHour until endHour

    fun isApproachingAt(selectedHour: Int): Boolean =
        selectedHour >= (startHour - 3).coerceAtLeast(0) && selectedHour < startHour

    fun formattedWindow(): String = "%02d:00 às %02d:00".format(startHour, if (endHour == 24) 23 else endHour).let {
        if (endHour == 24) "%02d:00 às 23:59".format(startHour) else it
    }
}

data class PeraStateResponse(
    val date: String,
    val hour: Int,
    val activeTrains: List<TrainArrivalRecord>,
    val branches: List<RailTerminalBranch>
)
