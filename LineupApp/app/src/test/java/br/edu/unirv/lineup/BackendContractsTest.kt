package br.edu.unirv.lineup

import br.edu.unirv.lineup.data.local.MockRailData
import br.edu.unirv.lineup.data.model.*
import br.edu.unirv.lineup.data.remote.*
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class BackendContractsTest {
    private val gson = Gson()

    @Test
    fun peraUsesIsoDateAndDailyScheduleFromServer() {
        assertEquals("2026-11-04", RailDates.iso("04/11/2026"))
        assertThrows(java.time.format.DateTimeParseException::class.java) { RailDates.iso("31/11/2026") }
        val response = gson.fromJson("""
            {"date":"2026-11-04","queryHour":9,"dailySchedule":[
              {"id":4,"prefix":"RUMO-04","trunkAxis":"RUMO_MAIRINQUE","trunkAxisTitle":"Rumo",
               "scheduledDate":"2026-11-04","arrivalHour":8,"departureHour":12,"commodity":"Soja",
               "wagonCount":140,"tonnage":14000,"lengthKm":2.4,"destinationTerminal":"T39","occupyingPera":true}
            ]}
        """.trimIndent(), PeraDto::class.java).model(emptyList())
        assertEquals("04/11/2026", response.date)
        assertEquals("RUMO-04", response.activeTrains.single().prefix)
        assertFalse(response.dailySchedule.single().isOccupyingAt(13))
    }

    @Test
    fun railPayloadsUseRequiredBackendFields() {
        val loco = LocomotiveRecord("LOC-1 (RUMO)", "RUMO", "GE", powerHp = 4500,
            operatorName = "Rumo", corridor = "Rumo (Mairinque)")
        val payload = gson.toJsonTree(LocomotiveDto.from(loco)).asJsonObject
        assertEquals("GE • 4500 HP", payload["modelPower"].asString)
        assertEquals("Rumo (Mairinque)", payload["operatorAxis"].asString)
        val roundTrip = gson.fromJson(payload, LocomotiveDto::class.java).model()
        assertEquals(4500, roundTrip.powerHp)
        val wagon = WagonDto("HPT-1", "LOC-1", "Fertilizante de Retorno",
            "105,0 ton (Hopper Reverso)", "Santos", "Rio Verde").model()
        assertEquals(105.0, wagon.capacityTons, 0.0)
        assertTrue(wagon.isReverseLogistics)
        assertEquals("Santos", WagonDto.from(wagon).originTerminal)
    }

    @Test
    fun roadPayloadKeepsMonthSlotsAndBackendNames() {
        val ids = RemoteIdentifiers()
        val dto = TruckScheduleDto("CAM-001-A", 17, "ABC-1D23 • Frota #123", "Transportadora",
            "Soja", "Vazio", 74.0, 184, 205)
        val schedule = dto.model(ids, emptyList())
        assertEquals(2, schedule.dayNumber)
        assertEquals(88, schedule.startSlot)
        assertEquals(109, schedule.endSlot)
        assertEquals("CAM-001-A", ids.remote("highwaySchedules", schedule.id))
        assertEquals(205, TruckScheduleDto.from(schedule, "CAM-001-A", "Transportadora").endSlot)
        val payload = gson.toJsonTree(TruckScheduleDto.from(schedule, "CAM-001-A", "Transportadora")).asJsonObject
        assertEquals(17, payload["lineNumber"].asInt)
        assertEquals("ABC-1D23 • Frota #123", payload["plateAndFleet"].asString)
        assertEquals("Transportadora", payload["carrierName"].asString)
    }

    @Test
    fun crossMidnightSchedulesRemainVisibleAndBlockFollowingDay() {
        val schedule = TruckSchedule(1, "LINHA-001", "T1", "ABC-1D23", 1,
            2, 92, 104, "Soja", "", 74.0)
        val line = HighwayLine("LINHA-001", 1, "SET-01", "Setor", "Grãos", listOf(schedule))
        assertNull(schedule.validateShape())
        assertEquals(0, schedule.startOn(3))
        assertEquals(8, schedule.endOn(3))
        assertEquals(1, line.trucksOn(3).size)
        assertTrue(line.hasOverlap(3, 0, 8))
        assertFalse(line.hasOverlap(3, 8, 12))
        assertTrue(schedule.windowLabel.contains("Dia 03 • 02:00"))
        assertNotNull(schedule.copy(dayNumber = 30).validateShape())
        assertNull(QuarterHour.parse("12:60"))
    }

    @Test
    fun allocationMovementAndDeletionKeepContiguousPositions() {
        fun allocation(id: Long, position: Int, loco: String) =
            WagonAllocation(id, position, "W$id", loco, loco, "Soja", 100.0, "T39")
        val original = listOf(allocation(1, 1, "L1"), allocation(2, 2, "L1"), allocation(3, 1, "L2"))
        val moved = RailAllocationOrder.place(original, original[1].copy(locomotiveCode = "L2", position = 1))
        assertEquals(listOf(1), moved.filter { it.locomotiveCode == "L1" }.map { it.position })
        assertEquals(listOf("W2", "W3"), moved.filter { it.locomotiveCode == "L2" }.map { it.wagonCode })
        val deleted = RailAllocationOrder.compact(moved.filterNot { it.id == 2L })
        assertEquals(1, deleted.single { it.locomotiveCode == "L2" }.position)
        assertThrows(IllegalArgumentException::class.java) {
            RailAllocationOrder.place(original, allocation(4, 8, "L1"))
        }
    }

    @Test
    fun allocatedWagonCannotBeDeletedOrSilentlyRecataloged() {
        val wagon = MockRailData.getWagons().first { w -> MockRailData.getAllocations().any { it.wagonCode == w.wagonCode } }
        val target = MockRailData.getLocomotives().first { it.locomotiveCode != wagon.locomotiveCode }
        assertThrows(IllegalArgumentException::class.java) { MockRailData.deleteWagon(null, wagon.wagonCode) }
        assertThrows(IllegalArgumentException::class.java) { MockRailData.saveWagon(null, wagon.copy(locomotiveCode = target.locomotiveCode), true) }
        assertEquals(wagon, MockRailData.getWagons().single { it.wagonCode == wagon.wagonCode })
        assertEquals(wagon.locomotiveCode, MockRailData.getAllocations().single { it.wagonCode == wagon.wagonCode }.locomotiveCode)
    }

    @Test
    fun newWagonRequiresExplicitAllocationAndDuplicateIsRejected() {
        val original = MockRailData.getWagons().first()
        val new = original.copy(wagonCode = "QA-UNIT-NEW")
        try {
            MockRailData.saveWagon(null,new)
            assertFalse(MockRailData.getAllocations().any { it.wagonCode == new.wagonCode })
            assertThrows(IllegalArgumentException::class.java) { MockRailData.saveWagon(null,new.copy(product="Outro produto")) }
            assertEquals(original.product,MockRailData.getWagons().single { it.wagonCode==new.wagonCode }.product)
        } finally { MockRailData.deleteWagon(null,new.wagonCode) }
    }

    @Test
    fun catalogsDecodeProfessorFieldNames() {
        val cargo = HighwayCargoDto("RDC-01", "Soja", "⬇ Descarga no Porto",
            "Tombador", "03h15min (13 slots de 15m)").model()
        assertEquals(13, cargo.dwellSlots)
        assertEquals(HighwayDirection.UNLOAD, cargo.direction)
        assertEquals(HighwayDirection.RETURN,
            HighwayCargoDto("RDC-02", "KCl", "⬆ Carga / Retorno Interior", "Bica", "2h (8 slots)").model().direction)
        val branch = BranchDto("RAMAL-01", "T39", "Outeirinhos", "Moega", "Soja", 320, true, 45.0).model()
        val line = HighwayLineDto(1, "LINHA-001 (Doca 001)", "Setor", "Grãos", emptyList())
            .model(RemoteIdentifiers(), emptyList(), emptyList())
        assertEquals("LINHA-001", line.code)
        assertEquals("T39", branch.name)
        assertTrue(branch.amvActive)
    }
}
