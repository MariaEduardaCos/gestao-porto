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
}
