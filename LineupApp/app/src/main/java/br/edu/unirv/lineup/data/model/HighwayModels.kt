package br.edu.unirv.lineup.data.model

/**
 * Módulo Rodoviário (RF017 a RF022 / RN016 a RN021).
 *
 * Convenções de tempo (RN016): o dia é dividido em 96 slots de 15 minutos (índices 0..95).
 * Um agendamento ocupa o intervalo semiaberto [startSlot, endSlot), com endSlot em 1..96
 * (96 = 24:00). Assim, um caminhão que sai às 05:00 (slot 20) libera a doca para outro que
 * entra às 05:00 sem caracterizar sobreposição.
 */
object QuarterHour {
    const val MINUTES_PER_SLOT = 15
    const val SLOTS_PER_DAY = 96
    const val DAYS_PER_MONTH = 30
    const val SLOTS_PER_MONTH = SLOTS_PER_DAY * DAYS_PER_MONTH // 2.880
    const val TOTAL_LINES = 180

    /** Slot (0..96) -> "HH:mm". O slot 96 é exibido como "24:00". */
    fun format(slot: Int): String {
        require(slot in 0..SLOTS_PER_DAY) { "Slot fora do intervalo 0..$SLOTS_PER_DAY: $slot" }
        val minutes = slot * MINUTES_PER_SLOT
        return "%02d:%02d".format(minutes / 60, minutes % 60)
    }

    /** "HH:mm" alinhado a quartos de hora -> slot. Retorna null para horários fora da grade. */
    fun parse(text: String): Int? {
        val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(text.trim()) ?: return null
        val (h, m) = match.destructured
        val minutes = h.toInt() * 60 + m.toInt()
        if (m.toInt() !in 0..59 || h.toInt() !in 0..24 || m.toInt() % MINUTES_PER_SLOT != 0 || minutes > 24 * 60) return null
        return minutes / MINUTES_PER_SLOT
    }

    /** Quantidade de slots -> "3h00m" / "16h45m". */
    fun duration(slots: Int): String {
        val minutes = slots * MINUTES_PER_SLOT
        return "%dh%02dm".format(minutes / 60, minutes % 60)
    }

    fun isValidDay(day: Int) = day in 1..DAYS_PER_MONTH

    fun lineCode(number: Int) = "LINHA-%03d".format(number)
}

/** Sentido operacional da carga (RN018). */
enum class HighwayDirection(val label: String, val arrow: String) {
    UNLOAD("↓ Descarga", "↓"),
    RETURN("↑ Retorno", "↑")
}

/** Catálogo de cargas rodoviárias com dwell time em slots de 15 min (RF021 / RN018). */
data class HighwayCargoItem(
    val cargoCode: String,
    val name: String,
    val direction: HighwayDirection,
    val equipment: String,
    val dwellSlots: Int
) {
    val dwellLabel: String get() = "$dwellSlots slots (${QuarterHour.duration(dwellSlots)})"
}

/** Caminhão / frota cadastrado (RF020 / RN019). */
data class RegisteredTruck(
    val truckCode: String,
    val plate: String,
    val fleetNumber: Int,
    val carrier: String,
    val configuration: String,
    val pbtcTons: Double,
    val defaultUnloadCargo: String = "",
    val defaultReturnCargo: String = ""
) {
    val fleetLabel: String get() = "Frota #$fleetNumber"
    val title: String get() = "$plate • $fleetLabel"
    val configurationLabel: String get() = "$configuration (%.1f t)".format(java.util.Locale.US, pbtcTons)

    companion object {
        /** Placa Mercosul (ABC-1D23) ou padrão antigo (ABC-1234), com ou sem hífen. */
        private val PLATE_REGEX = Regex("""^[A-Z]{3}-?\d[A-Z0-9]\d{2}$""")

        fun normalizePlate(raw: String): String {
            val clean = raw.trim().uppercase().replace(" ", "")
            return if (clean.length == 7 && !clean.contains('-')) "${clean.take(3)}-${clean.drop(3)}" else clean
        }

        fun isValidPlate(raw: String): Boolean = PLATE_REGEX.matches(normalizePlate(raw))
    }
}

/** Setores logísticos e Ecopátio regulador (RF019 / RN020). */
data class HighwaySector(
    val code: String,
    val name: String,
    val accessRoad: String,
    val firstLine: Int,
    val lastLine: Int,
    val capacityDescription: String,
    val status: String = "Operacional",
    val isRegulatorYard: Boolean = false
) {
    val lineCount: Int get() = if (isRegulatorYard) 0 else lastLine - firstLine + 1
    fun containsLine(number: Int) = !isRegulatorYard && number in firstLine..lastLine
}

/** Agendamento de um caminhão em uma doca, alinhado a quartos de hora (RN016). */
data class TruckSchedule(
    val id: Long = 0L,
    val lineCode: String,
    val truckCode: String,
    val plate: String,
    val fleetNumber: Int,
    val dayNumber: Int,
    val startSlot: Int,
    val endSlot: Int,
    val unloadCargo: String,
    val returnCargo: String,
    val pbtcTons: Double,
    val carrierName: String = ""
) {
    val absoluteStartSlot: Int get() = (dayNumber - 1) * QuarterHour.SLOTS_PER_DAY + startSlot
    val absoluteEndSlot: Int get() = (dayNumber - 1) * QuarterHour.SLOTS_PER_DAY + endSlot
    val endDayNumber: Int get() = (absoluteEndSlot - 1) / QuarterHour.SLOTS_PER_DAY + 1
    val endTimeSlot: Int get() = (absoluteEndSlot - 1) % QuarterHour.SLOTS_PER_DAY + 1
    val durationSlots: Int get() = endSlot - startSlot
    fun startOn(day: Int): Int = (absoluteStartSlot - (day - 1) * QuarterHour.SLOTS_PER_DAY).coerceIn(0, 96)
    fun endOn(day: Int): Int = (absoluteEndSlot - (day - 1) * QuarterHour.SLOTS_PER_DAY).coerceIn(0, 96)
    val label: String get() = "$plate • Frota #$fleetNumber"
    val windowLabel: String
        get() = "Dia %02d • %s → Dia %02d • %s (%s)".format(
            dayNumber, QuarterHour.format(startSlot), endDayNumber, QuarterHour.format(endTimeSlot),
            QuarterHour.duration(durationSlots)
        )

    fun overlaps(day: Int, start: Int, end: Int): Boolean =
        (day - 1) * 96 + start < absoluteEndSlot && (day - 1) * 96 + end > absoluteStartSlot

    /** Regras estruturais RN016 (independentes das demais docas). Retorna a mensagem de erro ou null. */
    fun validateShape(): String? = when {
        !QuarterHour.isValidDay(dayNumber) -> "Dia deve estar entre 1 e ${QuarterHour.DAYS_PER_MONTH}."
        startSlot !in 0 until QuarterHour.SLOTS_PER_DAY -> "Slot inicial deve estar entre 00:00 e 23:45."
        absoluteEndSlot !in 1..QuarterHour.SLOTS_PER_MONTH -> "A janela precisa terminar até o fim do dia 30."
        endSlot <= startSlot -> "O slot final deve ser posterior ao inicial."
        else -> null
    }
}

/** Doca física / linha de gate (RF017 / RF018 / RN017). */
data class HighwayLine(
    val code: String,
    val number: Int,
    val sectorCode: String,
    val sectorName: String,
    val cargoProfile: String,
    val trucks: List<TruckSchedule> = emptyList()
) {
    val displayName: String get() = "$code (Doca %03d)".format(number)

    fun trucksOn(day: Int): List<TruckSchedule> = trucks.filter { it.overlaps(day, 0, 96) }.sortedBy { it.absoluteStartSlot }

    fun findConflict(day: Int, startSlot: Int, endSlot: Int, ignoreTruckId: Long? = null): TruckSchedule? =
        trucks.firstOrNull { it.id != ignoreTruckId && it.overlaps(day, startSlot, endSlot) }

    /** RN017: uma doca recebe apenas um caminhão por slot de 15 minutos. */
    fun hasOverlap(dayNumber: Int, startSlot: Int, endSlot: Int, ignoreTruckId: Long? = null): Boolean =
        findConflict(dayNumber, startSlot, endSlot, ignoreTruckId) != null
}

/** Regras de validação compartilhadas entre ViewModel (alerta reativo) e camada local (defesa). */
object HighwayRules {
    /** RN016 + RN017. Retorna a mensagem amigável do primeiro problema encontrado ou null se válido. */
    fun validate(schedule: TruckSchedule, line: HighwayLine?): String? {
        schedule.validateShape()?.let { return it }
        if (line == null) return "Doca ${schedule.lineCode} não encontrada."
        val conflict = line.findConflict(schedule.dayNumber, schedule.startSlot, schedule.endSlot, schedule.id)
        return conflict?.let {
            "RN017: ${line.code} já está ocupada no Dia %02d das %s às %s por ${it.label}.".format(
                it.dayNumber, QuarterHour.format(it.startSlot), QuarterHour.format(it.endSlot)
            )
        }
    }
}
