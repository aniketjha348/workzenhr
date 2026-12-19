package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.performance.domain.CycleParticipant;
import com.workzenhr.modules.performance.domain.ReviewCycle;
import com.workzenhr.modules.performance.infrastructure.AppraisalTemplateRepository;
import com.workzenhr.modules.performance.infrastructure.CycleParticipantRepository;
import com.workzenhr.modules.performance.infrastructure.Feedback360Repository;
import com.workzenhr.modules.performance.infrastructure.ReviewCycleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReviewCycleServiceImplTest {

    private ReviewCycleRepository cycleRepository;
    private CycleParticipantRepository participantRepository;
    private AppraisalTemplateRepository templateRepository;
    private Feedback360Repository feedbackRepository;
    private ReviewCycleServiceImpl service;

    @BeforeEach
    void setUp() {
        cycleRepository = mock(ReviewCycleRepository.class);
        participantRepository = mock(CycleParticipantRepository.class);
        templateRepository = mock(AppraisalTemplateRepository.class);
        feedbackRepository = mock(Feedback360Repository.class);
        service = new ReviewCycleServiceImpl(cycleRepository, participantRepository, templateRepository,
                feedbackRepository);
        when(cycleRepository.save(any(ReviewCycle.class))).thenAnswer(inv -> inv.getArgument(0));
        when(participantRepository.save(any(CycleParticipant.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    static ReviewActorContext hr() {
        return new ReviewActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "u-hr", "emp-hr",
                List.of("performance:manage_cycles"));
    }

    static ReviewActorContext employee(String employeeId) {
        return new ReviewActorContext("tenant-1", employeeId + "@example.com", "EMPLOYEE", "u-" + employeeId,
                employeeId, List.of("performance:write"));
    }

    private static ReviewCycle cycle(String stage) {
        ReviewCycle cycle = new ReviewCycle();
        cycle.setId("cycle-1");
        cycle.setTenantId("tenant-1");
        cycle.setName("FY26 Annual Review");
        cycle.setTemplateId("template-1");
        cycle.setPeriodStart("2026-01-01");
        cycle.setPeriodEnd("2026-12-31");
        cycle.setStage(stage);
        cycle.setStatus("ACTIVE");
        return cycle;
    }

    private static CycleParticipant participant(String id, String employeeId, String reviewerId) {
        CycleParticipant p = new CycleParticipant();
        p.setId(id);
        p.setTenantId("tenant-1");
        p.setCycleId("cycle-1");
        p.setEmployeeId(employeeId);
        p.setReviewerId(reviewerId);
        p.setStage("SELF");
        return p;
    }

    private void stubCycle(ReviewCycle cycle, List<CycleParticipant> participants) {
        when(cycleRepository.findByIdAndTenantId(cycle.getId(), "tenant-1")).thenReturn(Optional.of(cycle));
        when(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc("tenant-1", cycle.getId()))
                .thenReturn(participants);
        when(participantRepository.findByIdAndTenantId(anyString(), anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            return participants.stream().filter(p -> id.equals(p.getId())).findFirst();
        });
    }

    // ------------------------------------------------------------------
    // Visibility / masking (acceptance criteria 1 and 3)
    // ------------------------------------------------------------------

    @Test
    void employeeCannotSeeManagerOrFinalRatingBeforeShare() {
        ReviewCycle cycle = cycle(CycleStage.SHARE);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        p.setSelfRating(3.0);
        p.setManagerRating(4.0);
        p.setCalibratedRating(4.5);
        p.setFinalRating(4.5);
        stubCycle(cycle, List.of(p));
        when(participantRepository.findByTenantIdAndEmployeeId("tenant-1", "emp-1")).thenReturn(List.of(p));

        ReviewCycleDetailDTO detail = service.getCycle(employee("emp-1"), "cycle-1");

        assertEquals(1, detail.participants().size());
        CycleParticipantDTO row = detail.participants().get(0);
        assertEquals(3.0, row.selfRating());
        assertNull(row.managerRating(), "manager rating must stay hidden before sharing");
        assertNull(row.managerComment());
        assertNull(row.finalRating(), "final rating must stay hidden before sharing");
        assertNull(row.calibratedRating(), "calibration is HR-only");
        assertFalse(row.canShare(), "the employee cannot share their own review");
        assertFalse(detail.actions().canAdvance(), "the employee cannot advance the cycle");
    }

    @Test
    void employeeSeesFinalRatingAfterShareAndCanAcknowledge() {
        ReviewCycle cycle = cycle(CycleStage.ACKNOWLEDGE);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        p.setFinalRating(4.5);
        p.setSharedAt(Instant.now());
        stubCycle(cycle, List.of(p));
        when(participantRepository.findByTenantIdAndEmployeeId("tenant-1", "emp-1")).thenReturn(List.of(p));

        ReviewCycleDetailDTO detail = service.getCycle(employee("emp-1"), "cycle-1");
        CycleParticipantDTO row = detail.participants().get(0);

        assertEquals(4.5, row.finalRating());
        assertNotNull(row.sharedAt());
        assertTrue(row.canAcknowledge());
        assertNull(row.calibratedRating());
    }

    @Test
    void outsiderGetsForbidden() {
        ReviewCycle cycle = cycle(CycleStage.SELF);
        stubCycle(cycle, List.of(participant("p1", "emp-1", "emp-2")));
        when(participantRepository.findByTenantIdAndEmployeeId("tenant-1", "emp-9")).thenReturn(List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getCycle(employee("emp-9"), "cycle-1"));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    @Test
    void dashboardOnlyListsCyclesTheCallerBelongsTo() {
        ReviewCycle mine = cycle(CycleStage.SELF);
        ReviewCycle other = cycle(CycleStage.SELF);
        other.setId("cycle-2");
        when(cycleRepository.findByTenantIdOrderByCreatedAtDesc("tenant-1")).thenReturn(List.of(mine, other));
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        when(participantRepository.findByTenantIdAndEmployeeId("tenant-1", "emp-1")).thenReturn(List.of(p));
        when(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc("tenant-1", "cycle-1"))
                .thenReturn(List.of(p));

        List<ReviewCycleDTO> rows = service.listCycles(employee("emp-1"));

        assertEquals(1, rows.size());
        assertEquals("cycle-1", rows.get(0).id());
        assertEquals("EMPLOYEE", rows.get(0).myRole());
    }

    // ------------------------------------------------------------------
    // Stage advance
    // ------------------------------------------------------------------

    @Test
    void advanceBlockedWhileSelfAssessmentsAreMissing() {
        ReviewCycle cycle = cycle(CycleStage.SELF);
        stubCycle(cycle, List.of(participant("p1", "emp-1", "emp-2")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.advanceCycle(hr(), "cycle-1"));

        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
        assertTrue(ex.getMessage().contains("self assessment"));
        verify(cycleRepository, never()).save(any());
    }

    @Test
    void advanceMovesStageAndParticipantStages() {
        ReviewCycle cycle = cycle(CycleStage.SELF);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        p.setSelfRating(3.5);
        stubCycle(cycle, List.of(p));

        ReviewCycleDetailDTO detail = service.advanceCycle(hr(), "cycle-1");

        assertEquals(CycleStage.MANAGER, detail.cycle().stage());
        assertEquals(CycleStage.MANAGER, p.getStage());
    }

    @Test
    void advancingFromCalibrationFreezesFinalRating() {
        ReviewCycle cycle = cycle(CycleStage.CALIBRATION);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        p.setManagerRating(3.5);
        p.setCalibratedRating(4.0);
        stubCycle(cycle, List.of(p));

        ReviewCycleDetailDTO detail = service.advanceCycle(hr(), "cycle-1");

        assertEquals(CycleStage.SHARE, detail.cycle().stage());
        assertEquals(4.0, p.getFinalRating());
    }

    @Test
    void advancingFromCalibrationFallsBackToManagerRating() {
        ReviewCycle cycle = cycle(CycleStage.CALIBRATION);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        p.setManagerRating(3.5);
        stubCycle(cycle, List.of(p));

        service.advanceCycle(hr(), "cycle-1");

        assertEquals(3.5, p.getFinalRating());
    }

    @Test
    void acknowledgeCompletesStageAndClosingRequiresEveryAck() {
        ReviewCycle cycle = cycle(CycleStage.ACKNOWLEDGE);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        p.setSharedAt(Instant.now());
        stubCycle(cycle, List.of(p));
        when(participantRepository.findByTenantIdAndEmployeeId("tenant-1", "emp-1")).thenReturn(List.of(p));
        when(participantRepository.findByIdAndTenantId("p1", "tenant-1")).thenReturn(Optional.of(p));

        // HR cannot close while the employee has not acknowledged.
        BusinessException blocked = assertThrows(BusinessException.class,
                () -> service.advanceCycle(hr(), "cycle-1"));
        assertEquals(ErrorCodes.CONFLICT, blocked.errorCode());

        service.submitStage(employee("emp-1"), "cycle-1",
                new CycleStageSubmitRequestDTO("acknowledge", "p1", null, null, null));
        assertNotNull(p.getAcknowledgedAt());
        assertEquals(CycleStage.DONE, p.getStage());

        ReviewCycleDetailDTO closed = service.advanceCycle(hr(), "cycle-1");
        assertEquals(CycleStage.CLOSED, closed.cycle().stage());
        assertEquals("COMPLETED", closed.cycle().status());
    }

    // ------------------------------------------------------------------
    // Stage-locked actions
    // ------------------------------------------------------------------

    @Test
    void selfSubmissionOnlyWorksInSelfStageForTheEmployee() {
        ReviewCycle cycle = cycle(CycleStage.MANAGER);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        stubCycle(cycle, List.of(p));
        when(participantRepository.findByTenantIdAndEmployeeId("tenant-1", "emp-1")).thenReturn(List.of(p));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submitStage(employee("emp-1"), "cycle-1",
                        new CycleStageSubmitRequestDTO("submit_self", "p1", 4.0, "good", null)));
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
    }

    @Test
    void managerShareRequiresFinalRating() {
        ReviewCycle cycle = cycle(CycleStage.SHARE);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        stubCycle(cycle, List.of(p));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submitStage(employee("emp-2"), "cycle-1",
                        new CycleStageSubmitRequestDTO("share", "p1", null, null, null)));
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
    }

    @Test
    void nonReviewerCannotSubmitManagerReview() {
        ReviewCycle cycle = cycle(CycleStage.MANAGER);
        CycleParticipant p = participant("p1", "emp-1", "emp-2");
        stubCycle(cycle, List.of(p));
        when(participantRepository.findByTenantIdAndEmployeeId("tenant-1", "emp-3")).thenReturn(List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submitStage(employee("emp-3"), "cycle-1",
                        new CycleStageSubmitRequestDTO("submit_manager", "p1", 4.0, null, null)));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    // ------------------------------------------------------------------
    // Calibration
    // ------------------------------------------------------------------

    @Test
    void calibrationIsHrOnly() {
        stubCycle(cycle(CycleStage.CALIBRATION), List.of(participant("p1", "emp-1", "emp-2")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.getCalibration(employee("emp-1"), "cycle-1"));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    @Test
    void calibrationDistributionAndNineBoxPlaceRows() {
        ReviewCycle cycle = cycle(CycleStage.CALIBRATION);
        CycleParticipant p1 = participant("p1", "emp-1", "emp-2");
        p1.setManagerRating(4.5);
        p1.setPotentialRating(3);
        CycleParticipant p2 = participant("p2", "emp-3", "emp-2");
        p2.setManagerRating(2.0);
        p2.setPotentialRating(1);
        stubCycle(cycle, List.of(p1, p2));

        CalibrationViewDTO view = service.getCalibration(hr(), "cycle-1");

        assertEquals(2, view.rows().size());
        int high = bucketCount(view.distribution(), "4.0–4.9");
        int low = bucketCount(view.distribution(), "2.0–2.9");
        assertEquals(1, high);
        assertEquals(1, low);
        NineBoxCellDTO star = cell(view.nineBox(), 3, 3);
        assertEquals(List.of("emp-1"), star.employeeNames());
        NineBoxCellDTO under = cell(view.nineBox(), 1, 1);
        assertEquals(List.of("emp-3"), under.employeeNames());
    }

    @Test
    void forcedDistributionAssignsQuotasByRank() {
        ReviewCycle cycle = cycle(CycleStage.CALIBRATION);
        List<CycleParticipant> parts = new ArrayList<>();
        double[] ratings = {5, 4.5, 4, 3.5, 3, 2.5, 2, 1.5, 1, 1};
        for (int i = 0; i < ratings.length; i++) {
            CycleParticipant p = participant("p" + i, "emp-" + i, "emp-mgr");
            p.setManagerRating(ratings[i]);
            parts.add(p);
        }
        stubCycle(cycle, parts);

        ForcedDistributionSuggestionDTO suggestion = service.previewForcedDistribution(hr(), "cycle-1",
                new ForcedDistributionRequestDTO(List.of(
                        new ForcedDistributionBandDTO(5d, 20),
                        new ForcedDistributionBandDTO(4d, 20),
                        new ForcedDistributionBandDTO(3d, 40),
                        new ForcedDistributionBandDTO(2d, 10),
                        new ForcedDistributionBandDTO(1d, 10))));

        assertEquals(10, suggestion.rows().size());
        assertEquals(2, suggestion.rows().stream().filter(r -> r.suggestedRating() == 5d).count());
        assertEquals(2, suggestion.rows().stream().filter(r -> r.suggestedRating() == 4d).count());
        assertEquals(4, suggestion.rows().stream().filter(r -> r.suggestedRating() == 3d).count());
        assertEquals(1, suggestion.rows().stream().filter(r -> r.suggestedRating() == 2d).count());
        assertEquals(1, suggestion.rows().stream().filter(r -> r.suggestedRating() == 1d).count());
        // Highest current rating lands in the highest band.
        assertEquals(5d, suggestion.rows().get(0).suggestedRating());
    }

    @Test
    void forcedDistributionRejectsPercentagesThatDoNotAddUp() {
        stubCycle(cycle(CycleStage.CALIBRATION), List.of(participant("p1", "emp-1", "emp-2")));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.previewForcedDistribution(hr(), "cycle-1",
                        new ForcedDistributionRequestDTO(List.of(new ForcedDistributionBandDTO(5d, 50)))));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
    }

    @Test
    void hikeBandsFollowTheFinalRating() {
        assertEquals(15, ReviewCycleServiceImpl.hikeBand(4.8).percent());
        assertEquals(10, ReviewCycleServiceImpl.hikeBand(4.2).percent());
        assertEquals(7, ReviewCycleServiceImpl.hikeBand(3.6).percent());
        assertEquals(4, ReviewCycleServiceImpl.hikeBand(3.0).percent());
        assertEquals(0, ReviewCycleServiceImpl.hikeBand(2.4).percent());
    }

    @Test
    void hikeRecommendationsSortByPercent() {
        ReviewCycle cycle = cycle(CycleStage.SHARE);
        CycleParticipant p1 = participant("p1", "emp-1", "emp-2");
        p1.setFinalRating(3.1);
        CycleParticipant p2 = participant("p2", "emp-3", "emp-2");
        p2.setFinalRating(4.6);
        stubCycle(cycle, List.of(p1, p2));

        List<HikeRecommendationDTO> rows = service.hikeRecommendations(hr(), "cycle-1");

        assertEquals(2, rows.size());
        assertEquals(15, rows.get(0).recommendedPct());
        assertEquals(4, rows.get(1).recommendedPct());
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Test
    void createRequiresActiveTemplateAndUniqueParticipants() {
        com.workzenhr.modules.performance.domain.AppraisalTemplate template =
                new com.workzenhr.modules.performance.domain.AppraisalTemplate();
        template.setId("template-1");
        template.setTenantId("tenant-1");
        template.setName("Annual");
        template.setStatus("ACTIVE");
        when(templateRepository.findByIdAndTenantId("template-1", "tenant-1")).thenReturn(Optional.of(template));
        when(cycleRepository.findByIdAndTenantId(anyString(), anyString())).thenReturn(Optional.empty());

        BusinessException duplicate = assertThrows(BusinessException.class,
                () -> service.createCycle(hr(), new ReviewCycleCreateRequestDTO(
                        "FY26", "template-1", "2026-01-01", "2026-12-31",
                        List.of(new CycleParticipantInputDTO("emp-1", null),
                                new CycleParticipantInputDTO("emp-1", null)),
                        null, null, null, null, null)));
        assertEquals(ErrorCodes.CONFLICT, duplicate.errorCode());

        template.setStatus("ARCHIVED");
        BusinessException archived = assertThrows(BusinessException.class,
                () -> service.createCycle(hr(), new ReviewCycleCreateRequestDTO(
                        "FY26", "template-1", "2026-01-01", "2026-12-31",
                        List.of(new CycleParticipantInputDTO("emp-1", null)),
                        null, null, null, null, null)));
        assertEquals(ErrorCodes.CONFLICT, archived.errorCode());
    }

    @Test
    void createRejectsParticipantOutsideTheTenantDirectory() {
        com.workzenhr.modules.performance.domain.AppraisalTemplate template =
                new com.workzenhr.modules.performance.domain.AppraisalTemplate();
        template.setId("template-1");
        template.setTenantId("tenant-1");
        template.setName("Annual");
        template.setStatus("ACTIVE");
        when(templateRepository.findByIdAndTenantId("template-1", "tenant-1")).thenReturn(Optional.of(template));
        com.workzenhr.platform.tenant.EmployeeDirectoryPort directory =
                mock(com.workzenhr.platform.tenant.EmployeeDirectoryPort.class);
        when(directory.isLiveEmployee("tenant-1", "emp-ghost")).thenReturn(false);
        ReviewCycleServiceImpl withDirectory = new ReviewCycleServiceImpl(cycleRepository,
                participantRepository, templateRepository, feedbackRepository, directory);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> withDirectory.createCycle(hr(), new ReviewCycleCreateRequestDTO(
                        "FY26", "template-1", "2026-01-01", "2026-12-31",
                        List.of(new CycleParticipantInputDTO("emp-ghost", null)),
                        null, null, null, null, null)));

        assertEquals("EMPLOYEE_NOT_FOUND", ex.errorCode());
        assertEquals(404, ex.status());
        verify(cycleRepository, never()).save(any());
    }

    @Test
    void employeeCannotLaunchCycles() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createCycle(employee("emp-1"), new ReviewCycleCreateRequestDTO(
                        "FY26", "template-1", "2026-01-01", "2026-12-31",
                        List.of(new CycleParticipantInputDTO("emp-1", null)),
                        null, null, null, null, null)));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    // ------------------------------------------------------------------

    private static int bucketCount(List<RatingBucketDTO> buckets, String label) {
        return buckets.stream().filter(b -> label.equals(b.label())).findFirst().orElseThrow().count();
    }

    private static NineBoxCellDTO cell(List<NineBoxCellDTO> cells, int performance, int potential) {
        return cells.stream()
                .filter(c -> c.performanceBox() == performance && c.potentialBox() == potential)
                .findFirst().orElseThrow();
    }
}
