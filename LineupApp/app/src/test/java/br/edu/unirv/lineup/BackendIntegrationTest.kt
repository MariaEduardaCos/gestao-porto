package br.edu.unirv.lineup

import br.edu.unirv.lineup.data.model.*
import br.edu.unirv.lineup.data.remote.BackendApiClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.UUID

class BackendIntegrationTest {
    private lateinit var api: BackendApiClient
    private val suffix = UUID.randomUUID().toString().take(8)

    @Before
    fun connectToSeparateTestServer() {
        val url = System.getProperty("lineup.integration.url").orEmpty()
        assumeTrue("Defina LINEUP_INTEGRATION_URL para executar contra o backend.", url.isNotBlank())
        api = BackendApiClient { url }
    }

    @Test
    fun readsAllThreeModulesFromProfessorBackend() = runBlocking {
        assertTrue(api.checkConnection())
        assertEquals(60, api.fetchAllBerths().size)
        assertEquals(3, api.fetchTideTables().size)
        assertTrue(api.fetchVessels().isNotEmpty())
        assertTrue(api.fetchCargos().isNotEmpty())
        assertTrue(api.fetchLocomotives().all { it.powerHp > 0 })
        assertTrue(api.fetchWagons().isNotEmpty())
        assertTrue(api.fetchAllocations().isNotEmpty())
        assertTrue(api.fetchRailArrivals().all { it.wagonCount > 0 && it.totalTonnage > 0 })
        assertTrue(api.fetchAxesAndYards().isNotEmpty())
        val state = api.fetchPeraState("04/11/2026", 9)
        assertEquals(6, state.dailySchedule.size)
        assertEquals(1, state.activeTrains.size)
        assertEquals(7, api.fetchHighwaySectors().size)
        assertEquals(30, api.fetchHighwayTrucks().size)
        assertEquals(11, api.fetchHighwayCargos().size)
        val lines = api.fetchHighwayLines()
        assertEquals(180, lines.size)
        assertEquals(180, lines.map { it.code }.distinct().size)
        assertTrue(lines.flatMap { it.trucks }.all { it.validateShape() == null })
        assertTrue(lines.flatMap { it.trucks }.any { it.endSlot > 96 })
    }

    @Test
    fun railWritesUseTextIdentifiersAndEncodedLocomotiveCodes() = runBlocking {
        val code = "QA-$suffix (Rumo)"
        val wagon = WagonRecord("QA-W-$suffix", code, "Hopper", "Soja", 100.0, "Rio Verde", "T39")
        var allocationId: Long? = null
        var arrivalId: Long? = null
        try {
            api.saveLocomotive(LocomotiveRecord(code, "QA", "GE", powerHp = 4500,
                operatorName = "Rumo", corridor = "Mairinque"), false)
            assertEquals(4500, api.fetchLocomotives().single { it.locomotiveCode == code }.powerHp)
            api.saveWagon(wagon, false)
            assertEquals(code, api.fetchWagons().single { it.wagonCode == wagon.wagonCode }.locomotiveCode)
            api.saveWagon(wagon.copy(product = "Milho"), true)
            api.saveAllocation(WagonAllocation(0, 1, wagon.wagonCode, code, code, "Milho", 100.0, "T39"), false)
            val allocation = api.fetchAllocations().single { it.wagonCode == wagon.wagonCode }
            allocationId = allocation.id
            api.saveAllocation(allocation.copy(product = "Soja"), true)
            assertEquals("Soja", api.fetchAllocations().single { it.id == allocation.id }.product)

            val arrival = TrainArrivalRecord(0, "QA-$suffix", code, "GE", "Rumo", "Mairinque",
                "05/11/2026", 0, 4, "Soja", 100, 10000, 2.0, "T39", "RAMAL-01")
            api.saveRailArrival(arrival, false)
            val saved = api.fetchRailArrivals().single { it.prefix == arrival.prefix }
            arrivalId = saved.id
            assertEquals(10000, saved.totalTonnage)
            api.saveRailArrival(saved.copy(endHour = 5), true)
            assertEquals(5, api.fetchRailArrivals().single { it.id == saved.id }.endHour)
        } finally {
            arrivalId?.let { api.deleteRailArrival(it) }
            allocationId?.let { api.deleteAllocation(it) }
            if (api.fetchWagons().any { it.wagonCode == wagon.wagonCode }) api.deleteWagon(wagon.wagonCode)
            if (api.fetchLocomotives().any { it.locomotiveCode == code }) api.deleteLocomotive(code)
        }
    }

    @Test
    fun highwayCrudPersistsMonthSlotsAndRejectsCollision() = runBlocking {
        val code = "QA-T-$suffix"
        val cargoCode = "QA-C-$suffix"
        val truck = RegisteredTruck(code, "QAZ-1B23", 999, "QA Transportes", "Rodotrem", 74.0, "Soja", "Vazio")
        try {
            api.saveHighwayTruck(truck, false)
            api.saveHighwayCargo(HighwayCargoItem(cargoCode, "QA Soja", HighwayDirection.UNLOAD, "Moega", 12), false)
            assertEquals(12, api.fetchHighwayCargos().single { it.cargoCode == cargoCode }.dwellSlots)
            api.saveHighwayCargo(HighwayCargoItem(cargoCode, "QA Soja", HighwayDirection.UNLOAD, "Moega", 8), true)
            assertEquals(8, api.fetchHighwayCargos().single { it.cargoCode == cargoCode }.dwellSlots)
            api.fetchHighwaySectors()
            api.fetchHighwayTrucks()
            val line = api.fetchHighwayLines().first()
            val absolute = (96..(2880 - 8)).first { slot ->
                slot % 96 <= 88 && !line.hasOverlap(slot / 96 + 1, slot % 96, slot % 96 + 8)
            }
            val schedule = TruckSchedule(0, line.code, code, truck.plate, truck.fleetNumber,
                absolute / 96 + 1, absolute % 96, absolute % 96 + 4, "QA Soja", "Vazio", 74.0)
            val saved = api.saveHighwaySchedule(schedule)
            assertEquals(absolute, saved.absoluteStartSlot)
            assertTrue(saved.id > 0)
            assertThrows(IllegalStateException::class.java) {
                runBlocking { api.saveHighwaySchedule(schedule) }
            }
            val updated = api.saveHighwaySchedule(saved.copy(endSlot = saved.endSlot + 4))
            assertEquals(8, updated.durationSlots)
            api.saveHighwayTruck(truck.copy(carrier = "QA Atualizada"), true)
            api.fetchHighwayTrucks()
            assertEquals("QA Atualizada",
                api.fetchHighwayLines().first().trucks.single { it.id == saved.id }.carrierName)
            assertEquals(1, api.deleteHighwayTruck(code))
            assertTrue(api.fetchHighwayLines().flatMap { it.trucks }.none { it.plate == truck.plate })
        } finally {
            if (api.fetchHighwayTrucks().any { it.truckCode == code }) api.deleteHighwayTruck(code)
            if (api.fetchHighwayCargos().any { it.cargoCode == cargoCode }) api.deleteHighwayCargo(cargoCode)
        }
    }

    @Test
    fun portScheduleCrudAndWindowChangesPersist() = runBlocking {
        val berth = Berth("QA-$suffix", "QA Berço", "QA", "14 m", CargoCategory.SOLID_VEG)
        var scheduleId: Long? = null
        try {
            api.saveCatalogItem("berths", berth.id, false, berth)
            val tide = api.fetchTideTables().first { it.activeMonth }
            val start = (1..27).first { tide.findFirstLowTideDayInRange(it.toDouble(), it + 2.0) == null }.toDouble()
            val schedule = api.createShipSchedule(berth.id,
                ShipSchedule(shipName = "QA Navio", startDay = start, endDay = start + 1))
            scheduleId = schedule.id
            api.updateShipSchedule(schedule.id, berth.id, schedule.copy(tonnage = 12345))
            api.moveOrResizeShip(schedule.id, start, start + 2, berth.id)
            val saved = api.fetchAllBerths().single { it.id == berth.id }.schedules.single()
            assertEquals(12345, saved.tonnage)
            assertEquals(start + 2, saved.endDay, 0.0)
        } finally {
            scheduleId?.let { api.deleteCatalogItem("schedules", it.toString()) }
            if (api.fetchAllBerths().any { it.id == berth.id }) api.deleteCatalogItem("berths", berth.id)
        }
    }
}
