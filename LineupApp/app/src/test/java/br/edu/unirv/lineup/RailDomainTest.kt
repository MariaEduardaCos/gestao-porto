package br.edu.unirv.lineup

import br.edu.unirv.lineup.data.local.MockRailData
import br.edu.unirv.lineup.data.model.TrainArrivalRecord
import org.junit.Assert.*
import org.junit.Test

class RailDomainTest {

    @Test
    fun testRN011_HourlyPeraOccupancyAndStatus() {
        val arrival = TrainArrivalRecord(
            id = 1L,
            prefix = "RUMO-GO-0403",
            locomotiveCode = "LOC-8815",
            locomotiveModel = "GE AC44i",
            operatorName = "Rumo Logística",
            trunkAxis = "Eixo Sul",
            date = "04/11/2026",
            startHour = 8,
            endHour = 12,
            cargoProduct = "Milho Exportação",
            wagonCount = 140,
            totalTonnage = 14200,
            lengthKm = 2.4,
            destinationHopper = "Moega T39",
            branchCode = "RAMAL-01"
        )

        assertEquals("Programada", arrival.statusAtHour(4))
        assertEquals("Em Aproximação (Descendo a Serra)", arrival.statusAtHour(6))
        assertTrue(arrival.isOccupyingAt(9))
        assertEquals("Ocupando a Pera (Em Operação)", arrival.statusAtHour(9))
        assertEquals("Concluída / Escoada", arrival.statusAtHour(12))
    }

    @Test
    fun testRN010_MaxWagonsAndLengthValidation() {
        val invalidTrain = TrainArrivalRecord(
            id = 0L,
            prefix = "TEST-01",
            locomotiveCode = "LOC-9042",
            locomotiveModel = "Wabtec",
            operatorName = "Rumo",
            trunkAxis = "Eixo Sul",
            date = "04/11/2026",
            startHour = 2,
            endHour = 6,
            cargoProduct = "Soja",
            wagonCount = 145, // Exceeds 140 limit
            totalTonnage = 14500,
            lengthKm = 2.5,
            destinationHopper = "Moega T39",
            branchCode = "RAMAL-01"
        )

        assertThrows(IllegalArgumentException::class.java) {
            MockRailData.saveArrival(null, invalidTrain)
        }
    }

    @Test
    fun testRN015_ToggleAmvStateUpdatesBranch() {
        val initial = MockRailData.getBranches(null).first { it.code == "RAMAL-01" }
        assertTrue(initial.amvActive)

        val toggled = MockRailData.toggleBranchAmv(null, "RAMAL-01", false)
        assertNotNull(toggled)
        assertFalse(toggled!!.amvActive)

        // Restore default
        MockRailData.toggleBranchAmv(null, "RAMAL-01", true)
    }
    @Test
    fun halfHourArrivalKeepsMinutesAndDoesNotOccupyAtNine() {
        val record = MockRailData.getArrivals().first().copy(startHour=9,startMinute=30,endHour=12,endMinute=0)
        assertFalse(record.isOccupyingAt(9))
        assertTrue(record.isApproachingAt(9))
        assertFalse(record.isApproachingAt(10))
        assertTrue(record.isOccupyingAt(10))
        assertFalse(record.isOccupyingAt(12))
        assertEquals("09:30 às 12:00",record.formattedWindow())
        assertEquals(150,record.endMinutes-record.startMinutes)
    }

    @Test
    fun newArrivalMustOccupyFourHours() {
        val record=MockRailData.getArrivals().first().copy(id=0,date="06/11/2026",startHour=0,endHour=2)
        assertThrows(IllegalArgumentException::class.java) { MockRailData.saveArrival(null,record) }
    }

}
