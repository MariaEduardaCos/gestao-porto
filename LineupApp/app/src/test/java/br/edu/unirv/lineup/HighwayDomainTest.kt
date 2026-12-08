package br.edu.unirv.lineup

import br.edu.unirv.lineup.data.local.MockHighwayData
import br.edu.unirv.lineup.data.model.HighwayDirection
import br.edu.unirv.lineup.data.model.HighwayLine
import br.edu.unirv.lineup.data.model.HighwayRules
import br.edu.unirv.lineup.data.model.QuarterHour
import br.edu.unirv.lineup.data.model.RegisteredTruck
import br.edu.unirv.lineup.data.model.TruckSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HighwayDomainTest {

    private fun schedule(id: Long, day: Int, start: Int, end: Int, line: String = "LINHA-001") = TruckSchedule(
        id = id, lineCode = line, truckCode = "TRK-008", plate = "KLM-7N45", fleetNumber = 108,
        dayNumber = day, startSlot = start, endSlot = end,
        unloadCargo = "Soja em Grãos (Exportação)", returnCargo = "", pbtcTons = 74.0
    )

    private val line = HighwayLine(
        code = "LINHA-001", number = 1, sectorCode = "SET-01", sectorName = "Gates Outeirinhos (T39/TES)",
        cargoProfile = "Grãos & Farelo (Rodotrem 74t)",
        trucks = listOf(schedule(1, day = 1, start = 8, end = 20)) // 02:00 → 05:00
    )

    @Before
    fun resetSeed() = MockHighwayData.resetToSeed()

    @Test
    fun rn016_quarterHourGrid() {
        assertEquals(96, QuarterHour.SLOTS_PER_DAY)
        assertEquals(2880, QuarterHour.SLOTS_PER_MONTH)
        assertEquals("00:00", QuarterHour.format(0))
        assertEquals("00:45", QuarterHour.format(3))
        assertEquals("18:45", QuarterHour.format(75))
        assertEquals("24:00", QuarterHour.format(96))
        assertEquals(75, QuarterHour.parse("18:45"))
        assertNull("Fora da grade de 15 min", QuarterHour.parse("18:50"))
        assertEquals("16h45m", QuarterHour.duration(67))
        assertEquals("3h00m", QuarterHour.duration(12))
    }

    @Test
    fun rn017_overlapIsHalfOpen() {
        assertTrue(line.hasOverlap(1, 10, 12, null))         // dentro da janela
        assertTrue(line.hasOverlap(1, 0, 9, null))           // invade o início
        assertFalse(line.hasOverlap(1, 20, 24, null))        // começa quando o outro sai
        assertFalse(line.hasOverlap(1, 0, 8, null))          // termina quando o outro entra
        assertFalse(line.hasOverlap(2, 10, 12, null))        // outro dia
        assertFalse(line.hasOverlap(1, 10, 12, 1L))          // o próprio agendamento em edição
    }

    @Test
    fun rules_rejectInvalidShapeAndCollisions() {
        assertNotNull(HighwayRules.validate(schedule(0, day = 31, start = 0, end = 4), line))
        assertNotNull(HighwayRules.validate(schedule(0, day = 30, start = 90, end = 100), line))
        assertNotNull(HighwayRules.validate(schedule(0, day = 1, start = 10, end = 10), line))
        assertNotNull(HighwayRules.validate(schedule(0, day = 1, start = 12, end = 30), line))
        assertNull(HighwayRules.validate(schedule(0, day = 1, start = 20, end = 32), line))
    }

    @Test
    fun rn019_mercosulPlate() {
        assertTrue(RegisteredTruck.isValidPlate("KLM-7N45"))
        assertTrue(RegisteredTruck.isValidPlate("klm7n45"))
        assertEquals("KLM-7N45", RegisteredTruck.normalizePlate("klm7n45"))
        assertFalse(RegisteredTruck.isValidPlate("KL-7N45"))
        assertFalse(RegisteredTruck.isValidPlate("KLM-NN45"))
    }

    @Test
    fun seed_matchesSpecificationAndHasNoCollisions() {
        val lines = MockHighwayData.getLines(null)
        assertEquals(180, lines.size)
        assertEquals("LINHA-001", lines.first().code)
        assertEquals("LINHA-180", lines.last().code)
        assertEquals(7, MockHighwayData.sectors.size) // 6 setores + ECO-01
        assertEquals(30, MockHighwayData.getTrucks(null).size)
        val cargos = MockHighwayData.getCargos(null)
        assertEquals(11, cargos.size)
        assertTrue(cargos.any { it.direction == HighwayDirection.RETURN })

        val all = lines.flatMap { it.trucks }
        assertTrue("~3.500 agendamentos esperados, veio ${all.size}", all.size in 3000..4000)
        all.forEach { assertNull(it.validateShape()) }
        lines.forEach { l ->
            l.trucks.forEach { s -> assertFalse("Colisão em ${s.lineCode}", l.hasOverlap(s.dayNumber, s.startSlot, s.endSlot, s.id)) }
        }
    }

    @Test
    fun localCrud_enforcesRulesAndCascadesTruckDeletion() {
        val first = MockHighwayData.getLines(null).first { it.trucksOn(1).isNotEmpty() }
        val busy = first.trucksOn(1).first()
        val collision = busy.copy(id = 0L, startSlot = busy.startSlot, endSlot = busy.startSlot + 1)
        assertThrows(IllegalArgumentException::class.java) { MockHighwayData.saveSchedule(null, collision) }

        val truckCode = busy.truckCode
        val linked = MockHighwayData.getSchedules(null).count { it.truckCode == truckCode }
        val removed = MockHighwayData.deleteTruck(null, truckCode)
        assertEquals(linked, removed) // RN024
        assertTrue(MockHighwayData.getSchedules(null).none { it.truckCode == truckCode })
    }
}
