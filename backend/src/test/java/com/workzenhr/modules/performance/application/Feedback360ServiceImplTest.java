package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.performance.domain.AppraisalTemplate;
import com.workzenhr.modules.performance.domain.CycleParticipant;
import com.workzenhr.modules.performance.domain.Feedback360;
import com.workzenhr.modules.performance.domain.ReviewCycle;
import com.workzenhr.modules.performance.infrastructure.AppraisalTemplateRepository;
import com.workzenhr.modules.performance.infrastructure.CycleParticipantRepository;
import com.workzenhr.modules.performance.infrastructure.Feedback360Repository;
import com.workzenhr.modules.performance.infrastructure.ReviewCycleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class Feedback360ServiceImplTest {

    private Feedback360Repository feedbackRepository;
    private CycleParticipantRepository participantRepository;
    private ReviewCycleRepository cycleRepository;
    private AppraisalTemplateRepository templateRepository;
    private Feedback360ServiceImpl service;

    @BeforeEach
    void setUp() {
        feedbackRepository = mock(Feedback360Repository.class);
        participantRepository = mock(CycleParticipantRepository.class);
        cycleRepository = mock(ReviewCycleRepository.class);
        templateRepository = mock(AppraisalTemplateRepository.class);
        service = new Feedback360ServiceImpl(feedbackRepository, participantRepository,
                cycleRepository, templateRepository);
        when(feedbackRepository.save(any(Feedback360.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static ReviewCycle cycle() {
        ReviewCycle cycle = new ReviewCycle();
        cycle.setId("cycle-1");
        cycle.setTenantId("tenant-1");
        cycle.setName("FY26");
        cycle.setTemplateId("template-1");
        cycle.setStage(CycleStage.SHARE);
        cycle.setStatus("ACTIVE");
        return cycle;
    }

    private static CycleParticipant participant() {
        CycleParticipant p = new CycleParticipant();
        p.setId("p1");
        p.setTenantId("tenant-1");
        p.setCycleId("cycle-1");
        p.setEmployeeId("emp-1");
        p.setReviewerId("emp-2");
        p.setSharedAt(Instant.now());
        return p;
    }

    private static Feedback360 feedback(String id, String relation, boolean anonymous, Integer rating,
                                        String comment) {
        Feedback360 f = new Feedback360();
        f.setId(id);
        f.setTenantId("tenant-1");
        f.setCycleId("cycle-1");
        f.setParticipantId("p1");
        f.setRevieweeEmployeeId("emp-1");
        f.setRaterEmployeeId("rater-" + id);
        f.setRelation(relation);
        f.setAnonymous(anonymous);
        f.setStatus("SUBMITTED");
        f.setRatingsJson(rating == null ? null : "{\"delivery\":" + rating + "}");
        f.setComment(comment);
        f.setSubmittedAt(Instant.now());
        return f;
    }

    private void stubCycleAndParticipant() {
        when(cycleRepository.findByIdAndTenantId("cycle-1", "tenant-1")).thenReturn(Optional.of(cycle()));
        when(participantRepository.findByIdAndTenantId("p1", "tenant-1")).thenReturn(Optional.of(participant()));
    }

    // ------------------------------------------------------------------
    // Aggregation threshold (acceptance criterion 2)
    // ------------------------------------------------------------------

    @Test
    void belowThresholdReturnsCountsOnly() {
        stubCycleAndParticipant();
        when(feedbackRepository.findByTenantIdAndParticipantIdOrderByCreatedAtAsc("tenant-1", "p1"))
                .thenReturn(List.of(feedback("f1", "PEER", true, 4, "Great"),
                        feedback("f2", "PEER", false, 5, "Solid")));

        Feedback360AggregateDTO aggregate = service.aggregate(ReviewCycleServiceImplTest.hr(), "cycle-1", "p1");

        assertFalse(aggregate.aggregateVisible());
        assertEquals(2, aggregate.responseCount());
        assertEquals(3, aggregate.threshold());
        assertNull(aggregate.averageRating());
        assertTrue(aggregate.comments().isEmpty());
        assertTrue(aggregate.byRelation().isEmpty());
    }

    @Test
    void aboveThresholdAggregatesAndSuppressesThinRelations() {
        stubCycleAndParticipant();
        when(feedbackRepository.findByTenantIdAndParticipantIdOrderByCreatedAtAsc("tenant-1", "p1"))
                .thenReturn(List.of(
                        feedback("f1", "PEER", true, 4, "Great"),
                        feedback("f2", "PEER", false, 5, "Solid"),
                        feedback("f3", "MANAGER", false, 3, null),
                        feedback("f4", "REPORTEE", true, 2, "Needs coaching")));

        Feedback360AggregateDTO aggregate = service.aggregate(ReviewCycleServiceImplTest.hr(), "cycle-1", "p1");

        assertTrue(aggregate.aggregateVisible());
        assertEquals(4, aggregate.responseCount());
        assertEquals(3.5, aggregate.averageRating());
        FeedbackRelationSummaryDTO peers = aggregate.byRelation().stream()
                .filter(r -> "PEER".equals(r.relation())).findFirst().orElseThrow();
        assertEquals(2, peers.count());
        assertEquals(4.5, peers.averageRating());
        assertEquals(1, aggregate.byRelation().size(), "relations below two responses are suppressed");
        assertEquals(3, aggregate.comments().size());
        assertTrue(aggregate.comments().get(0).anonymous());
        assertNull(aggregate.comments().get(0).authorName());
        assertFalse(aggregate.comments().get(1).anonymous());
    }

    @Test
    void revieweeCannotSeeAggregateBeforeShare() {
        when(cycleRepository.findByIdAndTenantId("cycle-1", "tenant-1")).thenReturn(Optional.of(cycle()));
        CycleParticipant p = participant();
        p.setSharedAt(null);
        when(participantRepository.findByIdAndTenantId("p1", "tenant-1")).thenReturn(Optional.of(p));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.aggregate(ReviewCycleServiceImplTest.employee("emp-1"), "cycle-1", "p1"));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    // ------------------------------------------------------------------
    // Invitations
    // ------------------------------------------------------------------

    @Test
    void duplicateRaterIsRejected() {
        stubCycleAndParticipant();
        Feedback360 existing = feedback("f1", "PEER", true, null, null);
        existing.setStatus("PENDING");
        when(feedbackRepository.findByTenantIdAndParticipantIdAndRaterEmployeeId(
                "tenant-1", "p1", "emp-9")).thenReturn(Optional.of(existing));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.requestFeedback(ReviewCycleServiceImplTest.employee("emp-2"), "cycle-1", "p1",
                        new FeedbackRequestCreateDTO(List.of(new FeedbackRaterInputDTO("emp-9", "PEER", null)))));
        assertEquals(ErrorCodes.CONFLICT, ex.errorCode());
    }

    @Test
    void onlyReviewerOrHrCanInviteRaters() {
        stubCycleAndParticipant();

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.requestFeedback(ReviewCycleServiceImplTest.employee("emp-3"), "cycle-1", "p1",
                        new FeedbackRequestCreateDTO(List.of(new FeedbackRaterInputDTO("emp-9", "PEER", null)))));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    @Test
    void anonymousDefaultsToTrueAndRaterIsMaskedFromHrList() {
        stubCycleAndParticipant();
        when(feedbackRepository.findByTenantIdAndParticipantIdAndRaterEmployeeId(
                "tenant-1", "p1", "emp-9")).thenReturn(Optional.empty());
        when(feedbackRepository.findByTenantIdAndParticipantIdOrderByCreatedAtAsc("tenant-1", "p1"))
                .thenReturn(List.of());

        service.requestFeedback(ReviewCycleServiceImplTest.hr(), "cycle-1", "p1",
                new FeedbackRequestCreateDTO(List.of(new FeedbackRaterInputDTO("emp-9", "PEER", null))));

        org.mockito.ArgumentCaptor<Feedback360> captor =
                org.mockito.ArgumentCaptor.forClass(Feedback360.class);
        org.mockito.Mockito.verify(feedbackRepository).save(captor.capture());
        assertTrue(captor.getValue().isAnonymous());
        assertEquals("emp-9", captor.getValue().getRaterEmployeeId());
    }

    // ------------------------------------------------------------------
    // Submission
    // ------------------------------------------------------------------

    private AppraisalTemplate template() {
        AppraisalTemplate template = new AppraisalTemplate();
        template.setId("template-1");
        template.setTenantId("tenant-1");
        template.setName("Annual");
        template.setRatingScaleMax(5);
        template.setStatus("ACTIVE");
        template.setQuestionsJson(PerformanceJson.write(List.of(
                new TemplateQuestionDTO("delivery", "Delivery", "RATING", 50, 5),
                new TemplateQuestionDTO("comments", "Comments", "TEXT", 0, null))));
        return template;
    }

    private Feedback360 pendingRequest() {
        Feedback360 f = feedback("f1", "PEER", true, null, null);
        f.setRaterEmployeeId("emp-3");
        f.setStatus("PENDING");
        return f;
    }

    @Test
    void raterSubmitsValidRatingsOnlyForTemplateQuestions() {
        when(feedbackRepository.findByIdAndTenantId("f1", "tenant-1"))
                .thenReturn(Optional.of(pendingRequest()));
        when(cycleRepository.findByIdAndTenantId("cycle-1", "tenant-1")).thenReturn(Optional.of(cycle()));
        when(templateRepository.findByIdAndTenantId("template-1", "tenant-1"))
                .thenReturn(Optional.of(template()));

        BusinessException unknown = assertThrows(BusinessException.class,
                () -> service.submitFeedback(ReviewCycleServiceImplTest.employee("emp-3"), "f1",
                        new FeedbackSubmitRequestDTO(Map.of("unknown", 4), null)));
        assertEquals(ErrorCodes.VALIDATION_FAILED, unknown.errorCode());

        Feedback360DTO dto = service.submitFeedback(ReviewCycleServiceImplTest.employee("emp-3"), "f1",
                new FeedbackSubmitRequestDTO(Map.of("delivery", 4), "Great collaborator"));
        assertEquals("SUBMITTED", dto.status());
        assertEquals(4, dto.ratings().get("delivery"));
    }

    @Test
    void onlyTheInvitedRaterCanSubmit() {
        when(feedbackRepository.findByIdAndTenantId("f1", "tenant-1"))
                .thenReturn(Optional.of(pendingRequest()));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submitFeedback(ReviewCycleServiceImplTest.employee("emp-9"), "f1",
                        new FeedbackSubmitRequestDTO(Map.of("delivery", 4), null)));
        assertEquals(ErrorCodes.FORBIDDEN, ex.errorCode());
    }

    @Test
    void emptyResponseIsRejected() {
        when(feedbackRepository.findByIdAndTenantId("f1", "tenant-1"))
                .thenReturn(Optional.of(pendingRequest()));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.submitFeedback(ReviewCycleServiceImplTest.employee("emp-3"), "f1",
                        new FeedbackSubmitRequestDTO(Map.of(), "  ")));
        assertEquals(ErrorCodes.VALIDATION_FAILED, ex.errorCode());
    }
}
