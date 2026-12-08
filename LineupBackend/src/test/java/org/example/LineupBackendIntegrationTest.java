package org.example;

import org.example.domain.port.BerthEntity;
import org.example.domain.port.CargoCategory;
import org.example.domain.port.ShipScheduleEntity;
import org.example.domain.port.RegisteredVesselEntity;
import org.example.exception.ResourceNotFoundException;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.example.dto.HighwayDtos.HighwayGanttSummaryDto;
import org.example.dto.HighwayDtos.TruckScheduleRequest;
import org.example.dto.PortDtos.BerthRequest;
import org.example.dto.PortDtos.LineupKpiMetricsDto;
import org.example.dto.PortDtos.ShipScheduleRequest;
import org.example.dto.RailDtos.PeraHourlyStateResponse;
import org.example.exception.BusinessRuleException;
import org.example.config.HttpLoggingFilter;
import org.example.service.HighwayService;
import org.example.service.PortService;
import org.example.service.RailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.CharacterEncodingFilter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest
class LineupBackendIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private HttpLoggingFilter httpLoggingFilter;

    private MockMvc mockMvc;

    @Autowired
    private PortService portService;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void shouldEditDockAndSerializeItsSchedulesWithSessionClosed() throws Exception {
        try {
            mockMvc.perform(post("/api/highway/lines").contentType("application/json").content("""
                {"lineNumber":181,"lineCode":"LINHA-181","sectorName":"Setor de teste",
                 "cargoProfile":"Contêineres • 8 operações/h","sectorColorHex":"#0284c7"}
                """)).andExpect(status().isCreated());
            mockMvc.perform(post("/api/highway/schedules").contentType("application/json").content("""
                {"truckId":"QA-TC11-181","lineNumber":181,"plateAndFleet":"ABC-1D23 • Frota #999",
                 "carrierName":"Teste","unloadingProduct":"Contêiner","loadingProduct":"Vazio",
                 "tonnage":41.5,"startSlot":2817,"endSlot":2824}
                """)).andExpect(status().isCreated());
            mockMvc.perform(put("/api/highway/lines/181").contentType("application/json").content("""
                {"lineNumber":181,"lineCode":"LINHA-181","sectorName":"Setor de teste",
                 "cargoProfile":"Contêineres • 10 operações/h","sectorColorHex":"#0284c7"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cargoProfile").value("Contêineres • 10 operações/h"))
                .andExpect(jsonPath("$.trucks[0].truckId").value("QA-TC11-181"));
            mockMvc.perform(get("/api/highway/lines/181"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cargoProfile").value("Contêineres • 10 operações/h"))
                .andExpect(jsonPath("$.trucks[0].truckId").value("QA-TC11-181"));
        } finally {
            try { highwayService.deleteLine(181); }
            catch (ResourceNotFoundException ignored) { }
        }
    }

    @Test
    void shouldDeleteCatalogVesselInOneStatementAndPreserveNotFoundContract() {
        String imo = "IMO-9900699";
        portService.createVessel(new RegisteredVesselEntity(imo, "QA exclusão atômica", "Panamax",
            "14.2m", 68500, "Nenhum", "Soja"));
        var stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        long before = stats.getPrepareStatementCount();
        try {
            portService.deleteVessel(imo);
            assertEquals(1, stats.getPrepareStatementCount() - before,
                "A exclusão não deve carregar ou contar o catálogo antes de remover");
            assertTrue(portService.getAllVessels().stream().noneMatch(v -> v.getImoCode().equals(imo)));
            assertThrows(ResourceNotFoundException.class, () -> portService.deleteVessel(imo));
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void shouldExposeRequestIdAndSeparateAuditAndResponseTimings() throws Exception {
        var result = mockMvc.perform(get("/api/port/vessels")).andExpect(status().isOk()).andReturn();
        String requestId = result.getResponse().getHeader("X-Request-Id");
        assertNotNull(requestId);
        assertTrue(result.getResponse().getHeader("Server-Timing").contains("audit;dur="));
        String logs = Files.readString(Paths.get(System.getProperty("logging.http.dir", "logs"), "http_requests.log"));
        assertTrue(logs.contains("METRICAS_HTTP id=" + requestId));
        assertTrue(logs.contains("total_servidor_ms="));
    }

    @Autowired
    private RailService railService;

    @Autowired
    private HighwayService highwayService;

    @BeforeEach
    void setupMockMvc() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(new CharacterEncodingFilter("UTF-8", true), httpLoggingFilter)
            .build();
    }

    @Test
    void shouldSeed60BerthsAndEnforceTideAndCollisionRules() {
        LineupKpiMetricsDto metrics = portService.getLineupMetrics(null, null);
        assertEquals(60, metrics.totalBerths(), "Devem existir os 60 berços oficiais da APS no Porto de Santos");
        assertTrue(metrics.totalScheduledShips() > 100, "Devem existir navios programados nos berços");
        assertFalse(metrics.lowTideDays().isEmpty(), "A tábua de marés ativa deve identificar dias de maré baixa");

        // Cadastra um berço de teste e testa as regras de maré baixa e colisão
        BerthEntity testBerth = portService.createBerth(new BerthRequest(
            "BERCO-TESTE-99",
            "Berço de Teste API REST",
            "Outeirinhos",
            "15.0m",
            CargoCategory.SOLID_VEG
        ));
        assertNotNull(testBerth);

        var slotDto = portService.findAvailableSlotInBerth("BERCO-TESTE-99", 2.0, null, null, null);
        assertTrue(slotDto.found());

        ShipScheduleEntity s1 = portService.createShipSchedule(new ShipScheduleRequest(
            "BERCO-TESTE-99",
            "MV Teste Santos I",
            "Trigo Importação",
            "Soja em Grãos",
            65000,
            slotDto.startDay(),
            slotDto.endDay(),
            "#16a34a",
            "Confirmado"
        ));
        assertNotNull(s1.getId());

        // Tentar agendar sobrepondo a mesma janela deve lançar BusinessRuleException
        assertThrows(BusinessRuleException.class, () -> portService.createShipSchedule(new ShipScheduleRequest(
            "BERCO-TESTE-99",
            "MV Colisor",
            "Nenhum",
            "Milho",
            50000,
            slotDto.startDay(),
            slotDto.endDay(),
            "#dc2626",
            "Programado"
        )));

        // Tentar agendar em um dia de maré baixa deve lançar BusinessRuleException
        int lowTideDay = metrics.lowTideDays().iterator().next();
        if (lowTideDay < 30) {
            assertThrows(BusinessRuleException.class, () -> portService.createShipSchedule(new ShipScheduleRequest(
                "BERCO-TESTE-99",
                "MV Maré Baixa",
                "Nenhum",
                "Soja",
                50000,
                lowTideDay,
                lowTideDay + 1.0,
                "#dc2626",
                "Programado"
            )));
        }

        portService.deleteBerth("BERCO-TESTE-99");
    }

    @Test
    void shouldProvideRailPeraStateAndCrud() {
        PeraHourlyStateResponse stateAt10h = railService.getPeraStateAtDateAndHour(LocalDate.of(2026, 11, 4), 10);
        assertNotNull(stateAt10h.occupyingTrain(), "Às 10:00 deve haver um supertrem ocupando a Pera Ferroviária");
        assertEquals(6, stateAt10h.dailySchedule().size(), "Devem existir 6 janelas de 4h de supertrens no dia");
        assertEquals(7, railService.getAllBranches().size());
        assertEquals(3, railService.getAllLocomotives().size());
    }

    @Test
    void shouldProvide180HighwayLinesAnd15MinSlots() {
        HighwayGanttSummaryDto summary = highwayService.getGanttSummary();
        assertEquals(180, summary.totalLines(), "Devem existir as 180 linhas/docas rodoviárias do Gantt");
        assertEquals(2880, summary.totalSlotsMonth(), "30 dias em intervalos de 15 min = 2.880 slots");

        var lines = highwayService.getLines(null, 1, 5, true);
        assertEquals(5, lines.size());
    }

    @Test
    void shouldLogHttpRequestAndResponseToStandardizedFile() throws Exception {
        mockMvc.perform(get("/api/port/berths"))
            .andExpect(status().isOk());

        Path consolidatedLog = Paths.get(System.getProperty("logging.http.dir", "logs"), "http_requests.log");
        assertTrue(Files.exists(consolidatedLog), "Arquivo logs/http_requests.log deve ser criado");

        String content = Files.readString(consolidatedLog);
        assertTrue(content.contains("GÊMEO DIGITAL PORTO DE SANTOS — LOG DE REQUISIÇÃO E RESPOSTA HTTP"));
        assertTrue(content.contains("URI              : /api/port/berths"));
        assertTrue(content.contains("Código HTTP      : 200 (OK)"));

        Path requestsDir = Paths.get(System.getProperty("logging.http.dir", "logs"), "requests");
        assertTrue(Files.exists(requestsDir), "Diretório logs/requests deve ser criado");
        try (var stream = Files.list(requestsDir)) {
            assertTrue(stream.findAny().isPresent(), "Deve haver arquivo individual de requisição criado");
        }
    }
    @Test
    void editingTideDayPreservesExistingScheduleIdsAndActivationDoesNotDeleteBookings() {
        var active = portService.getActiveTideTable();
        var before = portService.getAllShipSchedules(null).stream().map(ShipScheduleEntity::getId).sorted().toList();
        try {
            portService.updateDayTideStatus(active.getId(), new org.example.dto.PortDtos.TideDayStatusUpdateRequest(5,0.3,false));
            assertTrue(portService.getActiveTideTable().computeLowTideDays().contains(5));
            assertEquals(before, portService.getAllShipSchedules(null).stream().map(ShipScheduleEntity::getId).sorted().toList());
        } finally {
            portService.updateDayTideStatus(active.getId(), new org.example.dto.PortDtos.TideDayStatusUpdateRequest(5,1.5,true));
        }
        portService.activateTideTable(active.getId());
        assertEquals(before, portService.getAllShipSchedules(null).stream().map(ShipScheduleEntity::getId).sorted().toList());
    }

    @Test
    void newArrivalReplacesItsGeneratedSlotAndKeepsSixDailyWindows() {
        var arrival = new org.example.domain.rail.LocomotiveArrivalEntity("TEST-ARR-107", "LOC-9042", "Rumo Logística", "05/11/2026", "00:00", "04:00", "Soja", "140 vagões • 14000 t • 2.4 km • Prefixo: RUMO-MT-0507", "Rondonópolis", "T39", "Programada");
        try {
            railService.saveLocomotiveArrival(arrival);
            var state = railService.getPeraStateAtDateAndHour(LocalDate.of(2026,11,5),1);
            assertEquals(6,state.dailySchedule().size());
            assertEquals("RUMO-MT-0507",state.occupyingTrain().prefix());
        } finally { railService.deleteLocomotiveArrival("TEST-ARR-107"); }
    }

}

