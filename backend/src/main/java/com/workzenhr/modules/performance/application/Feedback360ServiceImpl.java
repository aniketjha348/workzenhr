package com.workzenhr.modules.performance.application;

import com.workzenhr.modules.performance.domain.AppraisalTemplate;
import com.workzenhr.modules.performance.domain.CycleParticipant;
import com.workzenhr.modules.performance.domain.Feedback360;
import com.workzenhr.modules.performance.domain.ReviewCycle;
import com.workzenhr.modules.performance.infrastructure.AppraisalTemplateRepository;
import com.workzenhr.modules.performance.infrastructure.CycleParticipantRepository;
import com.workzenhr.modules.performance.infrastructure.Feedback360Repository;
import com.workzenhr.modules.performance.infrastructure.ReviewCycleRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Implementation of {@link Feedback360Service} (issue #113).
 *
 * <p>Rules:
 * <ul>
 *   <li>Requests: a cycle manager or the participant's reviewer invites raters
 *       (relation SELF/PEER/REPORTEE/MANAGER). The rater must differ from the
 *       reviewee except for a SELF relation; one request per rater per
 *       participant (409 on duplicates). Anonymous defaults to true and is
 *       never reversible by readers.</li>
 *   <li>Submission: only the invited rater, only while PENDING; rating keys
 *       must belong to the cycle template's RATING questions and stay within
 *       each question's max score; at least one rating or a comment.</li>
 *   <li>Aggregation (acceptance criterion 2): served to HR, or to the
 *       reviewee only after their review is shared. Below
 *       {@link #ANONYMITY_THRESHOLD} submitted responses nothing but counts
 *       is returned; per-relation averages need at least two responses in
 *       that relation; anonymous comments never carry an author.</li>
 * </ul>
 *
 * <p>Honest limits: rater existence/reporting-line validation is deferred
 * (the directory port only enriches names), as are notifications.
 */
@Service
@Transactional(readOnly = true)
public class Feedback360ServiceImpl implements Feedback360Service {

    /** Minimum submitted responses before any aggregate is shown. */
    static final int ANONYMITY_THRESHOLD = 3;
    /** Minimum responses in one relation before its average is shown. */
    static final int RELATION_THRESHOLD = 2;

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_INSTANT;
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_SUBMITTED = "SUBMITTED";
    private static final Set<String> RELATIONS = Set.of("SELF", "PEER", "REPORTEE", "MANAGER");

    private final Feedback360Repository feedbackRepository;
    private final CycleParticipantRepository participantRepository;
    private final ReviewCycleRepository cycleRepository;
    private final AppraisalTemplateRepository templateRepository;
    private final EmployeeDirectoryPort directoryPort;

    public Feedback360ServiceImpl(Feedback360Repository feedbackRepository,
                                  CycleParticipantRepository participantRepository,
                                  ReviewCycleRepository cycleRepository,
                                  AppraisalTemplateRepository templateRepository) {
        this(feedbackRepository, participantRepository, cycleRepository, templateRepository, null);
    }

    @Autowired
    public Feedback360ServiceImpl(Feedback360Repository feedbackRepository,
                                  CycleParticipantRepository participantRepository,
                                  ReviewCycleRepository cycleRepository,
                                  AppraisalTemplateRepository templateRepository,
                                  EmployeeDirectoryPort directoryPort) {
        this.feedbackRepository = feedbackRepository;
        this.participantRepository = participantRepository;
        this.cycleRepository = cycleRepository;
        this.templateRepository = templateRepository;
        this.directoryPort = directoryPort;
    }

    // ------------------------------------------------------------------
    // Rater inbox
    // ------------------------------------------------------------------

    @Override
    public List<Feedback360DTO> listMyRequests(ReviewActorContext ctx) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            return List.of();
        }
        List<Feedback360> rows =
                nullToEmpty(feedbackRepository.findByTenantIdAndRaterEmployeeIdAndStatusOrderByCreatedAtAsc(
                        tenantId, ctx.employeeId(), STATUS_PENDING));
        Map<String, String> names = names(tenantId, employeeIds(rows));
        List<Feedback360DTO> out = new ArrayList<>();
        for (Feedback360 row : rows) {
            if (row != null) {
                out.add(toDTO(row, names, ctx, true));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Invite raters
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public List<Feedback360DTO> requestFeedback(ReviewActorContext ctx, String cycleId, String participantId,
                                                FeedbackRequestCreateDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        ReviewCycle cycle = findCycle(cycleId, tenantId);
        CycleParticipant participant = findParticipant(participantId, tenantId, cycle.getId());
        if (!PerformanceAccess.canManage(ctx) && !PerformanceAccess.isMe(ctx, participant.getReviewerId())) {
            throw PerformanceAccess.forbidden("Only the reviewer or a cycle manager can invite 360 raters.");
        }
        if (CycleStage.CLOSED.equals(cycle.getStage())) {
            throw PerformanceAccess.conflict("This cycle is closed.");
        }
        if (body == null || body.raters() == null || body.raters().isEmpty()) {
            throw PerformanceAccess.validation("Select at least one rater.");
        }
        Set<String> seen = new HashSet<>();
        for (FeedbackRaterInputDTO input : body.raters()) {
            if (input == null) {
                continue;
            }
            String raterId = PerformanceAccess.requireText(input.raterEmployeeId(), "Rater employee id is required.");
            String relation = input.relation() == null ? null : input.relation().trim().toUpperCase();
            if (relation == null || !RELATIONS.contains(relation)) {
                throw PerformanceAccess.validation("Relation must be SELF, PEER, REPORTEE or MANAGER.");
            }
            if (!"SELF".equals(relation) && raterId.equals(participant.getEmployeeId())) {
                throw PerformanceAccess.validation("The reviewee cannot rate themselves outside a SELF request.");
            }
            if (!seen.add(raterId)) {
                throw PerformanceAccess.conflict("The same rater is selected twice.");
            }
            if (directoryPort != null && !directoryPort.isLiveEmployee(tenantId, raterId)) {
                throw new com.workzenhr.common.BusinessException("EMPLOYEE_NOT_FOUND", 404, "Rater not found.");
            }
            Optional<Feedback360> existing = feedbackRepository
                    .findByTenantIdAndParticipantIdAndRaterEmployeeId(tenantId, participant.getId(), raterId);
            if (existing != null && existing.isPresent()) {
                throw PerformanceAccess.conflict("This rater was already invited for this participant.");
            }
            Feedback360 request = new Feedback360();
            request.setTenantId(tenantId);
            request.setCycleId(cycle.getId());
            request.setParticipantId(participant.getId());
            request.setRevieweeEmployeeId(participant.getEmployeeId());
            request.setRaterEmployeeId(raterId);
            request.setRelation(relation);
            request.setAnonymous(input.anonymous() == null || input.anonymous());
            request.setStatus(STATUS_PENDING);
            feedbackRepository.save(request);
        }
        return requestsForParticipant(ctx, tenantId, participant);
    }

    // ------------------------------------------------------------------
    // Rater submits
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public Feedback360DTO submitFeedback(ReviewActorContext ctx, String id, FeedbackSubmitRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        Feedback360 request = findRequest(id, tenantId);
        if (!PerformanceAccess.isMe(ctx, request.getRaterEmployeeId())) {
            throw PerformanceAccess.forbidden("Only the invited rater can submit this feedback.");
        }
        if (!STATUS_PENDING.equals(request.getStatus())) {
            throw PerformanceAccess.conflict("This feedback request was already answered.");
        }
        if (body == null) {
            throw PerformanceAccess.validation("Feedback details are required.");
        }
        Map<String, Integer> ratings = body.ratings() == null ? Map.of() : body.ratings();
        String comment = PerformanceAccess.blankToNull(body.comment());
        if (comment != null && comment.length() > 2000) {
            throw PerformanceAccess.validation("Comment must be at most 2000 characters.");
        }
        if (ratings.isEmpty() && comment == null) {
            throw PerformanceAccess.validation("Add at least one rating or a comment.");
        }
        Map<String, TemplateQuestionDTO> questions = ratingQuestions(tenantId, request.getCycleId());
        for (Map.Entry<String, Integer> entry : ratings.entrySet()) {
            TemplateQuestionDTO question = questions.get(entry.getKey());
            if (question == null) {
                throw PerformanceAccess.validation("Unknown rating question: " + entry.getKey());
            }
            int max = question.maxScore() == null ? 5 : question.maxScore();
            Integer value = entry.getValue();
            if (value == null || value < 1 || value > max) {
                throw PerformanceAccess.validation("Rating for \"" + question.label()
                        + "\" must be between 1 and " + max + ".");
            }
        }
        request.setRatingsJson(PerformanceJson.writeIntMap(ratings));
        request.setComment(comment);
        request.setStatus(STATUS_SUBMITTED);
        request.setSubmittedAt(Instant.now());
        Feedback360 saved = feedbackRepository.save(request);
        return toDTO(saved, names(tenantId, employeeIds(List.of(saved))), ctx, true);
    }

    // ------------------------------------------------------------------
    // Aggregate
    // ------------------------------------------------------------------

    @Override
    public Feedback360AggregateDTO aggregate(ReviewActorContext ctx, String cycleId, String participantId) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        ReviewCycle cycle = findCycle(cycleId, tenantId);
        CycleParticipant participant = findParticipant(participantId, tenantId, cycle.getId());
        boolean manage = PerformanceAccess.canManage(ctx);
        boolean reviewee = PerformanceAccess.isMe(ctx, participant.getEmployeeId());
        if (!manage && !(reviewee && participant.getSharedAt() != null)) {
            throw PerformanceAccess.forbidden(
                    "Only HR or the employee (after sharing) can view aggregated feedback.");
        }

        List<Feedback360> rows =
                nullToEmpty(feedbackRepository.findByTenantIdAndParticipantIdOrderByCreatedAtAsc(
                        tenantId, participant.getId()));
        List<Feedback360> submitted = rows.stream()
                .filter(r -> r != null && STATUS_SUBMITTED.equals(r.getStatus()))
                .toList();
        int pending = (int) rows.stream().filter(r -> r != null && STATUS_PENDING.equals(r.getStatus())).count();
        Map<String, String> names = names(tenantId, employeeIds(rows));
        String employeeName = names.get(participant.getEmployeeId());

        int responseCount = submitted.size();
        if (responseCount < ANONYMITY_THRESHOLD) {
            return new Feedback360AggregateDTO(participant.getId(), employeeName, responseCount, pending,
                    ANONYMITY_THRESHOLD, false, null, List.of(), List.of(),
                    "At least " + ANONYMITY_THRESHOLD + " responses are needed before results are shown.");
        }

        double sum = 0;
        int count = 0;
        Map<String, double[]> byRelation = new LinkedHashMap<>();
        List<FeedbackCommentDTO> comments = new ArrayList<>();
        for (Feedback360 row : submitted) {
            List<Integer> values = PerformanceJson.numericValues(row.getRatingsJson());
            for (Integer value : values) {
                sum += value;
                count++;
            }
            // [0] rating sum, [1] rating count, [2] response count. The
            // response count (not the rating count) drives suppression:
            // one response with many ratings must never reveal that rater.
            double[] relationAgg = byRelation.computeIfAbsent(row.getRelation(), k -> new double[3]);
            relationAgg[0] += values.stream().mapToInt(Integer::intValue).sum();
            relationAgg[1] += values.size();
            relationAgg[2] += 1;
            String comment = PerformanceAccess.blankToNull(row.getComment());
            if (comment != null) {
                String author = row.isAnonymous() ? null : names.get(row.getRaterEmployeeId());
                comments.add(new FeedbackCommentDTO(author, comment, row.isAnonymous()));
            }
        }
        Double average = count == 0 ? null : Math.round(sum / count * 100d) / 100d;
        List<FeedbackRelationSummaryDTO> relationSummaries = new ArrayList<>();
        boolean suppressed = false;
        for (Map.Entry<String, double[]> entry : byRelation.entrySet()) {
            int relationResponses = (int) entry.getValue()[2];
            if (relationResponses < RELATION_THRESHOLD) {
                suppressed = true;
                continue;
            }
            int relationRatings = (int) entry.getValue()[1];
            Double relationAverage = relationRatings == 0 ? null
                    : Math.round(entry.getValue()[0] / relationRatings * 100d) / 100d;
            relationSummaries.add(new FeedbackRelationSummaryDTO(entry.getKey(), relationResponses, relationAverage));
        }
        String note = suppressed
                ? "Per-relation averages are hidden when a relation has fewer than "
                + RELATION_THRESHOLD + " responses."
                : null;
        return new Feedback360AggregateDTO(participant.getId(), employeeName, responseCount, pending,
                ANONYMITY_THRESHOLD, true, average, relationSummaries, comments, note);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private List<Feedback360DTO> requestsForParticipant(ReviewActorContext ctx, String tenantId,
                                                        CycleParticipant participant) {
        List<Feedback360> rows =
                nullToEmpty(feedbackRepository.findByTenantIdAndParticipantIdOrderByCreatedAtAsc(
                        tenantId, participant.getId()));
        Map<String, String> names = names(tenantId, employeeIds(rows));
        List<Feedback360DTO> out = new ArrayList<>();
        for (Feedback360 row : rows) {
            if (row != null) {
                out.add(toDTO(row, names, ctx, false));
            }
        }
        return out;
    }

    private Feedback360DTO toDTO(Feedback360 row, Map<String, String> names, ReviewActorContext ctx,
                                 boolean forRaterInbox) {
        boolean raterIsMe = PerformanceAccess.isMe(ctx, row.getRaterEmployeeId());
        boolean showRater = !row.isAnonymous() || raterIsMe;
        boolean showContent = raterIsMe || !row.isAnonymous();
        List<TemplateQuestionDTO> questions = forRaterInbox
                ? ratingQuestionList(row.getTenantId(), row.getCycleId())
                : List.of();
        return new Feedback360DTO(
                row.getId(),
                row.getParticipantId(),
                row.getRevieweeEmployeeId(),
                names.get(row.getRevieweeEmployeeId()),
                showRater ? row.getRaterEmployeeId() : null,
                showRater ? names.get(row.getRaterEmployeeId()) : null,
                row.getRelation(),
                row.isAnonymous(),
                row.getStatus(),
                showContent ? PerformanceJson.readIntMap(row.getRatingsJson()) : null,
                showContent ? row.getComment() : null,
                row.getSubmittedAt() == null ? null : ISO.format(row.getSubmittedAt()),
                questions);
    }

    private List<TemplateQuestionDTO> ratingQuestionList(String tenantId, String cycleId) {
        List<TemplateQuestionDTO> out = new ArrayList<>();
        for (TemplateQuestionDTO question : ratingQuestions(tenantId, cycleId).values()) {
            out.add(question);
        }
        return out;
    }

    private Map<String, TemplateQuestionDTO> ratingQuestions(String tenantId, String cycleId) {
        ReviewCycle cycle = findCycle(cycleId, tenantId);
        Optional<AppraisalTemplate> template =
                templateRepository.findByIdAndTenantId(cycle.getTemplateId(), tenantId);
        if (template == null || template.isEmpty()) {
            return Map.of();
        }
        Map<String, TemplateQuestionDTO> out = new HashMap<>();
        for (TemplateQuestionDTO question : AppraisalTemplateServiceImpl.questionsOf(template.get())) {
            if (question != null && "RATING".equals(question.type())) {
                out.put(question.key(), question);
            }
        }
        return out;
    }

    private ReviewCycle findCycle(String cycleId, String tenantId) {
        if (cycleId == null || cycleId.isBlank()) {
            throw PerformanceAccess.notFound("Review cycle not found.");
        }
        Optional<ReviewCycle> found = cycleRepository.findByIdAndTenantId(cycleId, tenantId);
        if (found == null || found.isEmpty()) {
            throw PerformanceAccess.notFound("Review cycle not found.");
        }
        return found.get();
    }

    private CycleParticipant findParticipant(String participantId, String tenantId, String cycleId) {
        if (participantId == null || participantId.isBlank()) {
            throw PerformanceAccess.notFound("Cycle participant not found.");
        }
        Optional<CycleParticipant> found = participantRepository.findByIdAndTenantId(participantId, tenantId);
        if (found == null || found.isEmpty() || !cycleId.equals(found.get().getCycleId())) {
            throw PerformanceAccess.notFound("Cycle participant not found.");
        }
        return found.get();
    }

    private Feedback360 findRequest(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw PerformanceAccess.notFound("Feedback request not found.");
        }
        Optional<Feedback360> found = feedbackRepository.findByIdAndTenantId(id, tenantId);
        if (found == null || found.isEmpty()) {
            throw PerformanceAccess.notFound("Feedback request not found.");
        }
        return found.get();
    }

    private List<String> employeeIds(List<Feedback360> rows) {
        Set<String> ids = new java.util.LinkedHashSet<>();
        for (Feedback360 row : rows) {
            if (row != null) {
                if (row.getRevieweeEmployeeId() != null) {
                    ids.add(row.getRevieweeEmployeeId());
                }
                if (row.getRaterEmployeeId() != null) {
                    ids.add(row.getRaterEmployeeId());
                }
            }
        }
        return new ArrayList<>(ids);
    }

    private Map<String, String> names(String tenantId, List<String> ids) {
        if (directoryPort == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new HashMap<>();
        var summaries = directoryPort.summariesById(tenantId, ids);
        if (summaries != null) {
            summaries.forEach((id, summary) -> {
                if (summary != null && summary.displayName() != null) {
                    out.put(id, summary.displayName());
                }
            });
        }
        return out;
    }

    private static <T> List<T> nullToEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
