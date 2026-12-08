package org.example.service;

import org.example.domain.rail.*;
import org.example.dto.RailDtos.*;
import org.example.exception.ResourceNotFoundException;
import org.example.repository.rail.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;
import org.example.exception.BusinessRuleException;
import java.util.ArrayList;
import java.util.List;

@Service
@Transactional
public class RailService {

    private final RailTerminalBranchRepository branchRepository;
    private final RailAxisYardRepository axisYardRepository;
    private final LocomotiveRepository locomotiveRepository;
    private final WagonRepository wagonRepository;
    private final WagonAllocationRepository allocationRepository;
    private final LocomotiveArrivalRepository arrivalRepository;
    private final TrainCompositionRepository trainCompositionRepository;

    public RailService(
        RailTerminalBranchRepository branchRepository,
        RailAxisYardRepository axisYardRepository,
        LocomotiveRepository locomotiveRepository,
        WagonRepository wagonRepository,
        WagonAllocationRepository allocationRepository,
        LocomotiveArrivalRepository arrivalRepository,
        TrainCompositionRepository trainCompositionRepository
    ) {
        this.branchRepository = branchRepository;
        this.axisYardRepository = axisYardRepository;
        this.locomotiveRepository = locomotiveRepository;
        this.wagonRepository = wagonRepository;
        this.allocationRepository = allocationRepository;
        this.arrivalRepository = arrivalRepository;
        this.trainCompositionRepository = trainCompositionRepository;
    }

    // =========================================================================
    // RAMAIS, MOEGAS SUBTERRÂNEAS & CHAVES AMV DA PERA FERROVIÁRIA
    // =========================================================================
    @Transactional(readOnly = true)
    public List<RailTerminalBranchEntity> getAllBranches() {
        return branchRepository.findAllByOrderByLoopAnglePositionAsc();
    }

    public RailTerminalBranchEntity saveBranch(RailTerminalBranchEntity branch) {
        if (branch.getForecastCarsPerDay() < 0) throw new IllegalArgumentException("Previsão diária deve ser positiva ou zero.");
        return branchRepository.save(branch);
    }

    public RailTerminalBranchEntity toggleBranchAmvSwitch(String code, boolean active) {
        RailTerminalBranchEntity branch = branchRepository.findById(code)
            .orElseThrow(() -> new ResourceNotFoundException("Ramal/Moega não encontrado: " + code));
        branch.setSwitchActive(active);
        if (branch.getForecastCarsPerDay() < 0) throw new IllegalArgumentException("Previsão diária deve ser positiva ou zero.");
        return branchRepository.save(branch);
    }

    public void deleteBranch(String code) {
        if (!branchRepository.existsById(code)) {
            throw new ResourceNotFoundException("Ramal/Moega não encontrado: " + code);
        }
        branchRepository.deleteById(code);
    }

    // =========================================================================
    // EIXOS DA SERRA DO MAR & PÁTIOS DE TRIAGEM FIPS
    // =========================================================================
    @Transactional(readOnly = true)
    public List<RailAxisYardEntity> getAllAxesAndYards() {
        return axisYardRepository.findAll();
    }

    public RailAxisYardEntity saveAxisYard(RailAxisYardEntity entity) {
        return axisYardRepository.save(entity);
    }

    public void deleteAxisYard(String code) {
        if (!axisYardRepository.existsById(code)) {
            throw new ResourceNotFoundException("Eixo/Pátio não encontrado: " + code);
        }
        axisYardRepository.deleteById(code);
    }

    // =========================================================================
    // LOCOMOTIVAS & VAGÕES
    // =========================================================================
    @Transactional(readOnly = true)
    public List<LocomotiveEntity> getAllLocomotives() {
        return locomotiveRepository.findAll();
    }

    @Transactional(readOnly = true)
    public LocomotiveEntity getLocomotiveByCode(String code) {
        return locomotiveRepository.findById(code)
            .orElseThrow(() -> new ResourceNotFoundException("Locomotiva não encontrada: " + code));
    }

    public LocomotiveEntity saveLocomotive(LocomotiveRequest req) {
        LocomotiveEntity entity = locomotiveRepository.findById(req.locomotiveCode().trim())
            .orElseGet(() -> new LocomotiveEntity(req.locomotiveCode().trim(), req.modelPower(), req.operatorAxis()));
        entity.setPrefix(req.prefix());
        entity.setModelPower(req.modelPower().trim());
        entity.setOperatorAxis(req.operatorAxis().trim());
        return locomotiveRepository.save(entity);
    }

    public void deleteLocomotive(String code) {
        if (!locomotiveRepository.existsById(code)) {
            throw new ResourceNotFoundException("Locomotiva não encontrada: " + code);
        }
        locomotiveRepository.deleteById(code);
    }

    @Transactional(readOnly = true)
    public List<WagonEntity> getAllWagons(String locomotiveCode) {
        if (locomotiveCode != null && !locomotiveCode.isBlank()) {
            return wagonRepository.findByLocomotive_LocomotiveCode(locomotiveCode);
        }
        return wagonRepository.findAll();
    }

    public WagonEntity saveWagon(WagonRequest req) {
        WagonEntity wagon = wagonRepository.findById(req.wagonCode().trim())
            .orElseGet(() -> new WagonEntity(
                req.wagonCode().trim(),
                req.product(),
                req.capacity(),
                req.originTerminal(),
                req.destinationTerminal()
            ));
        wagon.setProduct(req.product().trim());
        wagon.setCapacity(req.capacity().trim());
        wagon.setOriginTerminal(req.originTerminal().trim());
        wagon.setDestinationTerminal(req.destinationTerminal().trim());

        if (req.locomotiveCode() != null && !req.locomotiveCode().isBlank()) {
            locomotiveRepository.findById(req.locomotiveCode().trim()).ifPresent(wagon::setLocomotive);
        }
        return wagonRepository.save(wagon);
    }

    public void deleteWagon(String wagonCode) {
        WagonEntity wagon = wagonRepository.findById(wagonCode)
            .orElseThrow(() -> new ResourceNotFoundException("Vagão não encontrado: " + wagonCode));
        if (allocationRepository.findAll().stream().anyMatch(a -> a.getWagonCode().equals(wagonCode)))
            throw new BusinessRuleException("Vagão alocado. Desaloque o vagão da locomotiva antes de excluí-lo.");
        if (wagon.getLocomotive() != null) {
            wagon.getLocomotive().getWagons().remove(wagon);
        }
        wagonRepository.delete(wagon);
    }

    // =========================================================================
    // ALOCAÇÃO DE VAGÕES & CHEGADAS DE LOCOMOTIVAS
    // =========================================================================
    @Transactional(readOnly = true)
    public List<WagonAllocationEntity> getAllWagonAllocations(String locomotiveCode) {
        if (locomotiveCode != null && !locomotiveCode.isBlank()) {
            return allocationRepository.findByLocomotiveCodeOrderByPositionOrderAsc(locomotiveCode);
        }
        return allocationRepository.findAll();
    }

    public WagonAllocationEntity saveWagonAllocation(WagonAllocationEntity allocation) {
        WagonEntity wagon = wagonRepository.findById(allocation.getWagonCode())
            .orElseThrow(() -> new BusinessRuleException("RN012: vagão não cadastrado."));
        if (wagon.getLocomotive() == null || !wagon.getLocomotive().getLocomotiveCode().equals(allocation.getLocomotiveCode()))
            throw new BusinessRuleException("RN012: vagão pertence a outra locomotiva.");
        if (allocationRepository.findAll().stream().anyMatch(a -> a.getWagonCode().equals(allocation.getWagonCode())
            && !a.getAllocationId().equals(allocation.getAllocationId())))
            throw new BusinessRuleException("RN012: vagão já está alocado. Desaloque antes de mover.");
        if (allocation.getAllocationId() == null || allocation.getAllocationId().isBlank()) {
            allocation.setAllocationId(String.format("ALC-%03d", allocationRepository.count() + 1));
        }
        return allocationRepository.save(allocation);
    }

    public void deleteWagonAllocation(String allocationId) {
        if (!allocationRepository.existsById(allocationId)) {
            throw new ResourceNotFoundException("Alocação de vagão não encontrada: " + allocationId);
        }
        allocationRepository.deleteById(allocationId);
    }

    @Transactional(readOnly = true)
    public List<LocomotiveArrivalEntity> getAllLocomotiveArrivals() {
        return arrivalRepository.findAllByOrderByStartTimeAsc();
    }

    private static final DateTimeFormatter RAIL_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    private int minutes(String time) {
        if ("24:00".equals(time) || "23:59".equals(time)) return 1440;
        LocalTime value = LocalTime.parse(time);
        return value.getHour() * 60 + value.getMinute();
    }

    private String arrivalPrefix(LocomotiveArrivalEntity a) {
        if (a.getWagonSummary().contains("Prefixo: ")) return a.getWagonSummary().substring(a.getWagonSummary().indexOf("Prefixo: ") + 9).trim();
        var match = Pattern.compile("\\(([A-Z]+-[A-Z]+-[0-9]+)\\)").matcher(a.getLocomotiveCode());
        return match.find() ? match.group(1) : a.getArrivalId();
    }

    public LocomotiveArrivalEntity saveLocomotiveArrival(LocomotiveArrivalEntity arrival) {
        LocalDate date = LocalDate.parse(arrival.getDateFormatted(), RAIL_DATE);
        int start = minutes(arrival.getStartTime()), end = minutes(arrival.getEndTime());
        if (start < 0 || start >= 1440 || end <= start || end > 1440)
            throw new IllegalArgumentException("Janela ferroviária inválida.");
        var previous = arrival.getArrivalId() == null ? null : arrivalRepository.findById(arrival.getArrivalId()).orElse(null);
        if (previous == null && end - start != 240) throw new BusinessRuleException("RN011: nova chegada deve ocupar exatamente quatro horas.");
        for (var other : arrivalRepository.findAll()) {
            if (!other.getArrivalId().equals(arrival.getArrivalId()) && other.getDateFormatted().equals(arrival.getDateFormatted())
                && start < minutes(other.getEndTime()) && end > minutes(other.getStartTime()))
                throw new BusinessRuleException("RN011: colisão com chegada " + other.getArrivalId());
        }
        if (arrival.getArrivalId() == null || arrival.getArrivalId().isBlank()) {
            int sequence = 101;
            while (arrivalRepository.existsById(String.format("ARR-%03d", sequence))) sequence++;
            arrival.setArrivalId(String.format("ARR-%03d", sequence));
        }
        String prefix = arrivalPrefix(arrival);
        var oldCompositions = previous == null ? List.<TrainCompositionEntity>of() : trainCompositionRepository
            .findByScheduledDateOrderByArrivalHourAsc(LocalDate.parse(previous.getDateFormatted(), RAIL_DATE));
        var composition = oldCompositions.stream().filter(c -> c.getPrefix().equals(arrivalPrefix(previous))).findFirst().orElse(null);
        if (composition == null) {
            // Generated demonstration slots are replaced by the explicitly registered arrival.
            var daily = trainCompositionRepository.findByScheduledDateOrderByArrivalHourAsc(date);
            if (daily.isEmpty()) daily = generateDefaultTrainSchedulesForDate(date);
            var overlap = daily.stream()
                .filter(c -> start < c.getArrivalHour()*60+c.getArrivalMinute()+c.getDurationMinutes()
                    && end > c.getArrivalHour()*60+c.getArrivalMinute()).toList();
            trainCompositionRepository.deleteAll(overlap);
            trainCompositionRepository.flush();
            composition = new TrainCompositionEntity();
        }
        var countMatch = Pattern.compile("^(\\d+)").matcher(arrival.getWagonSummary());
        int count = countMatch.find() ? Integer.parseInt(countMatch.group(1)) : 0;
        if (count < 1 || count > 140) throw new BusinessRuleException("RN010: informe entre 1 e 140 vagões.");
        var lengthMatch = Pattern.compile("([0-9.,]+) km").matcher(arrival.getWagonSummary());
        double length = lengthMatch.find() ? Double.parseDouble(lengthMatch.group(1).replace(',', '.')) : count * 2.4 / 140;
        if (length <= 0 || length > 2.4) throw new BusinessRuleException("RN010: comprimento máximo de 2,4 km.");
        composition.setPrefix(prefix); composition.setScheduledDate(date);
        composition.setArrivalHour(start/60); composition.setArrivalMinute(start%60);
        composition.setDurationHours((int)Math.ceil((end-start)/60.0)); composition.setDurationMinutes(end-start);
        composition.setTrunkAxis(arrival.getOperatorAxis().contains("MRS") ? TrunkAxis.MRS_CREMALHEIRA : TrunkAxis.RUMO_MAIRINQUE);
        composition.setOriginState(arrival.getOriginTerminal()); composition.setDestinationTerminal(arrival.getDestinationTerminal());
        composition.setCommodity(arrival.getProduct()); composition.setWagonCount(count); composition.setLengthKm(length);
        var tonMatch = Pattern.compile("([0-9.,]+)\\s*t(?:\\s|$)").matcher(arrival.getWagonSummary());
        int tonnage = count*100;
        if (tonMatch.find()) {
            String number = tonMatch.group(1);
            if (number.matches("[0-9]{1,3}(\\.[0-9]{3})+")) number = number.replace(".", "");
            tonnage = (int)Double.parseDouble(number.replace(',', '.'));
        }
        composition.setTonnage(tonnage); composition.setTrainColorHex(composition.getTrunkAxis().getColorHex());
        trainCompositionRepository.save(composition);
        return arrivalRepository.save(arrival);
    }

    public void deleteLocomotiveArrival(String arrivalId) {
        var arrival = arrivalRepository.findById(arrivalId)
            .orElseThrow(() -> new ResourceNotFoundException("Chegada de locomotiva não encontrada: " + arrivalId));
        var date = LocalDate.parse(arrival.getDateFormatted(), RAIL_DATE);
        trainCompositionRepository.deleteAll(trainCompositionRepository.findByScheduledDateOrderByArrivalHourAsc(date)
            .stream().filter(c -> c.getPrefix().equals(arrivalPrefix(arrival))).toList());
        arrivalRepository.delete(arrival);
    }

    // =========================================================================
    // PROGRAMAÇÃO HORÁRIA DA PERA FERROVIÁRIA (00:00 ÀS 23:00)
    // =========================================================================
    public PeraHourlyStateResponse getPeraStateAtDateAndHour(LocalDate date, int hour) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        int clampedHour = Math.max(0, Math.min(23, hour));

        List<TrainCompositionEntity> compositions = trainCompositionRepository
            .findByScheduledDateOrderByArrivalHourAsc(targetDate);
        if (compositions.isEmpty()) {
            compositions = generateDefaultTrainSchedulesForDate(targetDate);
        }

        List<TrainHourlySnapshotDto> snapshots = new ArrayList<>();
        TrainHourlySnapshotDto occupyingTrain = null;
        List<TrainHourlySnapshotDto> approaching = new ArrayList<>();

        for (TrainCompositionEntity tc : compositions) {
            TrainHourlySnapshotDto snap = toHourlySnapshot(tc, clampedHour);
            snapshots.add(snap);
            if (snap.occupyingPera() && occupyingTrain == null) {
                occupyingTrain = snap;
            }
            if (snap.approaching()) {
                approaching.add(snap);
            }
        }

        List<RailTerminalBranchEntity> branches = branchRepository.findAllByOrderByLoopAnglePositionAsc();
        int activeBranches = (int) branches.stream().filter(RailTerminalBranchEntity::isSwitchActive).count();

        return new PeraHourlyStateResponse(
            targetDate,
            clampedHour,
            String.format("%02d:00", clampedHour),
            activeBranches,
            branches.size(),
            occupyingTrain,
            approaching,
            snapshots
        );
    }

    public TrainCompositionEntity createTrainComposition(TrainCompositionRequest req) {
        LocalDate targetDate = req.scheduledDate() != null ? req.scheduledDate() : LocalDate.now();
        List<TrainCompositionEntity> existingForDate = trainCompositionRepository
            .findByScheduledDateOrderByArrivalHourAsc(targetDate);
        if (existingForDate.isEmpty()) {
            existingForDate = new ArrayList<>(generateDefaultTrainSchedulesForDate(targetDate));
        }
        List<TrainCompositionEntity> overlapping = existingForDate.stream()
            .filter(tc -> tc.isOccupyingPeraAt(req.arrivalHour()))
            .toList();
        if (!overlapping.isEmpty()) {
            trainCompositionRepository.deleteAll(overlapping);
            trainCompositionRepository.flush();
        }

        TrainCompositionEntity entity = new TrainCompositionEntity(
            req.prefix().trim(),
            req.trunkAxis(),
            req.originState().trim(),
            req.destinationTerminal().trim(),
            req.commodity().trim(),
            req.wagonCount() > 0 ? req.wagonCount() : 140,
            req.lengthKm() > 0 ? req.lengthKm() : 2.40,
            req.tonnage() > 0 ? req.tonnage() : 14000,
            targetDate,
            req.arrivalHour(),
            req.durationHours() > 0 ? req.durationHours() : 4,
            req.trainColorHex() != null && !req.trainColorHex().isBlank() ? req.trainColorHex() : req.trunkAxis().getColorHex()
        );
        return trainCompositionRepository.save(entity);
    }

    public void deleteTrainComposition(Long id) {
        if (!trainCompositionRepository.existsById(id)) {
            throw new ResourceNotFoundException("Composição de supertrem não encontrada: " + id);
        }
        trainCompositionRepository.deleteById(id);
    }

    public List<TrainCompositionEntity> generateDefaultTrainSchedulesForDate(LocalDate date) {
        int daySeed = date.getDayOfMonth();
        List<TrainCompositionEntity> list = List.of(
            new TrainCompositionEntity(
                String.format("RUMO-MT-%02d01", daySeed),
                TrunkAxis.RUMO_MAIRINQUE,
                "Rondonópolis (MT) via Embu-Guaçu",
                "Moega Subterrânea T39 — Corredor de Exportação",
                "Soja em Grãos",
                140, 2.40, 14000,
                date, 0, 4, "#0284c7"
            ),
            new TrainCompositionEntity(
                String.format("MRS-MG-%02d02", daySeed),
                TrunkAxis.MRS_CREMALHEIRA,
                "Uberaba (MG) / Paulínia via Paranapiacaba",
                "Moega Subterrânea TES / Cofco",
                "Açúcar VHP & Farelo",
                136, 2.32, 13600,
                date, 4, 4, "#ea580c"
            ),
            new TrainCompositionEntity(
                String.format("RUMO-GO-%02d03", daySeed),
                TrunkAxis.RUMO_MAIRINQUE,
                "Rio Verde (GO) via Ramal Mairinque-Santos",
                "Moega Açucareira Macuco / TEAG",
                "Milho Exportação",
                140, 2.40, 14200,
                date, 8, 4, "#16a34a"
            ),
            new TrainCompositionEntity(
                String.format("MRS-SP-%02d04", daySeed),
                TrunkAxis.MRS_CREMALHEIRA,
                "Interior SP via Cremalheira Paranapiacaba",
                "Terminal Celulose Outeirinhos (T14/T15)",
                "Celulose Fibra Curta (Eucalipto)",
                128, 2.18, 12400,
                date, 12, 4, "#0d9488"
            ),
            new TrainCompositionEntity(
                String.format("RUMO-MT-%02d05", daySeed),
                TrunkAxis.RUMO_MAIRINQUE,
                "Sorriso / Lucas do Rio Verde (MT) via Embu-Guaçu",
                "Moega Subterrânea T39 — Corredor de Exportação",
                "Farelo de Soja & Soja Granel",
                140, 2.40, 14100,
                date, 16, 4, "#2563eb"
            ),
            new TrainCompositionEntity(
                String.format("MRS-PL-%02d06", daySeed),
                TrunkAxis.MRS_CREMALHEIRA,
                "Paulínia / Triângulo Mineiro via Paranapiacaba",
                "Terminal Fertilizantes Outeirinhos (T16/T17)",
                "Descarga Açúcar / Retorno Fertilizante KCl",
                132, 2.25, 13100,
                date, 20, 4, "#7c3aed"
            )
        );
        return trainCompositionRepository.saveAll(list);
    }

    private TrainHourlySnapshotDto toHourlySnapshot(TrainCompositionEntity tc, int queryHour) {
        return new TrainHourlySnapshotDto(
            tc.getId(),
            tc.getPrefix(),
            tc.getTrunkAxis(),
            tc.getTrunkAxis().getTitle(),
            tc.getOriginState(),
            tc.getDestinationTerminal(),
            tc.getCommodity(),
            tc.getWagonCount(),
            tc.getLengthKm(),
            tc.getTonnage(),
            tc.getScheduledDate(),
            tc.getArrivalHour(),
            tc.getDepartureHour(),
            tc.getDurationHours(),
            tc.getScheduleWindowFormatted(),
            tc.getTrainColorHex(),
            tc.isOccupyingPeraAt(queryHour),
            tc.isApproachingAt(queryHour),
            tc.getLoopProgressAtHour(queryHour),
            tc.isLoadedAtHour(queryHour),
            tc.getStatusAtHour(queryHour),
            tc.getArrivalMinute(), tc.getDepartureMinute()
        );
    }
}

