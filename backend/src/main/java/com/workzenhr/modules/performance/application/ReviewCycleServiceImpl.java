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
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Implementation of {@link ReviewCycleService} (issue #113).
 *
 * <p>Stage model: the cycle walks SELF → MANAGER → CALIBRATION → SHARE →
 * ACKNOWLEDGE → CLOSED; HR ({@code performance:manage_cycles}) advances it.
 * Every participant action is stage-locked:
 * <ul>
 *   <li>SELF: the participant submits their self assessment.</li>
 *   <li>MANAGER: the assigned reviewer (or HR) submits the manager review.</li>
 *   <li>CALIBRATION: HR sets calibrated ratings / potential ratings.</li>
 *   <li>SHARE: the reviewer (or HR) shares the final rating; advancing into
 *       SHARE stamps {@code finalRating = calibratedRating ?? managerRating}.</li>
 *   <li>ACKNOWLEDGE: the participant acknowledges a shared review.</li>
 * </ul>
 *
 * <p>Visibility (acceptance criteria 1 and 3): the employee never sees the
 * manager rating/comment, calibrated rating or final rating before
 * {@code sharedAt} is stamped; after sharing they see the final rating but
 * never the calibrated one or the potential rating. Calibration, forced
 * distribution and hike recommendations are HR-only.
 *
 * <p>Supplied participant/reviewer ids are re-validated through the
 * tenant-scoped directory port: every participant must be a live employee of
 * the tenant and every reviewer (when set) an active employee.
 *
 * <p>Honest limits (documented in docs/modules/performance.md):
 * notifications and tenant audit writes are deferred, and cycle listing
 * loads participants per cycle (a tenant with hundreds of cycles would want
 * a projection query).
 */
@Service
@Transactional(readOnly = true)
public class ReviewCycleServiceImpl implements ReviewCycleService {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_INSTANT;

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_ARCHIVED = "ARCHIVED";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String PENDING = "PENDING";

    private final ReviewCycleRepository cycleRepository;
    private final CycleParticipantRepository participantRepository;
    private final AppraisalTemplateRepository templateRepository;
    private final Feedback360Repository feedbackRepository;
    private final EmployeeDirectoryPort directoryPort;

    public ReviewCycleServiceImpl(ReviewCycleRepository cycleRepository,
                                  CycleParticipantRepository participantRepository,
                                  AppraisalTemplateRepository templateRepository,
                                  Feedback360Repository feedbackRepository) {
        this(cycleRepository, participantRepository, templateRepository, feedbackRepository, null);
    }

    @Autowired
    public ReviewCycleServiceImpl(ReviewCycleRepository cycleRepository,
                                  CycleParticipantRepository participantRepository,
                                  AppraisalTemplateRepository templateRepository,
                                  Feedback360Repository feedbackRepository,
                                  EmployeeDirectoryPort directoryPort) {
        this.cycleRepository = cycleRepository;
        this.participantRepository = participantRepository;
        this.templateRepository = templateRepository;
        this.feedbackRepository = feedbackRepository;
        this.directoryPort = directoryPort;
    }

    // ------------------------------------------------------------------
    // Dashboard
    // ------------------------------------------------------------------

    @Override
    public List<ReviewCycleDTO> listCycles(ReviewActorContext ctx) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        List<ReviewCycle> cycles = nullToEmpty(cycleRepository.findByTenantIdOrderByCreatedAtDesc(tenantId));
        List<CycleParticipant> mine = myParticipantRows(ctx, tenantId);
        List<CycleParticipant> reviewing = myReviewerRows(ctx, tenantId);
        List<Feedback360> myFeedback = myPendingFeedback(ctx, tenantId);

        List<ReviewCycleDTO> out = new ArrayList<>();
        for (ReviewCycle cycle : cycles) {
            if (cycle == null) {
                continue;
            }
            List<CycleParticipant> parts =
                    nullToEmpty(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc(
                            tenantId, cycle.getId()));
            List<CycleParticipant> myParts = filterByCycle(mine, cycle.getId());
            List<CycleParticipant> reviewParts = filterByCycle(reviewing, cycle.getId());
            boolean pendingFeedback = myFeedback.stream()
                    .anyMatch(f -> cycle.getId().equals(f.getCycleId()));
            if (!isVisible(ctx, myParts, reviewParts, pendingFeedback)) {
                continue;
            }
            Placement placement = placement(cycle, parts, myParts, reviewParts, pendingFeedback, ctx);
            out.add(toCycleDTO(cycle, parts, placement, templateName(tenantId, cycle.getTemplateId())));
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Create / participants
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public ReviewCycleDetailDTO createCycle(ReviewActorContext ctx, ReviewCycleCreateRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx, "Only cycle managers can launch a review cycle.");
        if (body == null) {
            throw PerformanceAccess.validation("Cycle details are required.");
        }
        String name = PerformanceAccess.requireText(body.name(), "Cycle name is required.");
        if (name.length() < 2 || name.length() > 160) {
            throw PerformanceAccess.validation("Cycle name must be between 2 and 160 characters.");
        }
        String templateId = PerformanceAccess.requireText(body.templateId(), "An appraisal template is required.");
        AppraisalTemplate template = findTemplate(templateId, tenantId);
        if (STATUS_ARCHIVED.equals(template.getStatus())) {
            throw PerformanceAccess.conflict("This appraisal template is archived; pick an active one.");
        }
        String periodStart = requireDate(body.periodStart(), "Period start");
        String periodEnd = requireDate(body.periodEnd(), "Period end");
        if (periodEnd.compareTo(periodStart) < 0) {
            throw PerformanceAccess.validation("Period end must be on or after period start.");
        }
        if (body.participants() == null || body.participants().isEmpty()) {
            throw PerformanceAccess.validation("At least one participant is required.");
        }
        Set<String> seen = new HashSet<>();
        for (CycleParticipantInputDTO input : body.participants()) {
            if (input == null) {
                continue;
            }
            String employeeId = PerformanceAccess.requireText(input.employeeId(), "Participant employee id is required.");
            if (!seen.add(employeeId)) {
                throw PerformanceAccess.conflict("An employee appears twice in this cycle.");
            }
            String reviewerId = PerformanceAccess.blankToNull(input.reviewerId());
            if (reviewerId != null && reviewerId.equals(employeeId)) {
                throw PerformanceAccess.validation("A participant cannot be their own reviewer.");
            }
            validateDirectory(tenantId, employeeId, reviewerId);
        }

        ReviewCycle cycle = new ReviewCycle();
        cycle.setTenantId(tenantId);
        cycle.setName(name);
        cycle.setTemplateId(templateId);
        cycle.setPeriodStart(periodStart);
        cycle.setPeriodEnd(periodEnd);
        cycle.setStage(CycleStage.SELF);
        cycle.setStatus(STATUS_ACTIVE);
        cycle.setSelfDueDate(PerformanceAccess.blankToNull(body.selfDueDate()));
        cycle.setManagerDueDate(PerformanceAccess.blankToNull(body.managerDueDate()));
        cycle.setCalibrationDueDate(PerformanceAccess.blankToNull(body.calibrationDueDate()));
        cycle.setShareDueDate(PerformanceAccess.blankToNull(body.shareDueDate()));
        cycle.setAcknowledgeDueDate(PerformanceAccess.blankToNull(body.acknowledgeDueDate()));
        cycle.setCreatedByEmail(ctx == null ? null : ctx.actorEmail());
        ReviewCycle saved = cycleRepository.save(cycle);

        for (CycleParticipantInputDTO input : body.participants()) {
            if (input == null) {
                continue;
            }
            CycleParticipant participant = new CycleParticipant();
            participant.setTenantId(tenantId);
            participant.setCycleId(saved.getId());
            participant.setEmployeeId(input.employeeId().trim());
            participant.setReviewerId(PerformanceAccess.blankToNull(input.reviewerId()));
            participant.setStage(CycleStage.SELF);
            participantRepository.save(participant);
        }
        return getCycle(ctx, saved.getId());
    }

    @Override
    @Transactional
    public ReviewCycleDetailDTO addParticipant(ReviewActorContext ctx, String id, CycleParticipantInputDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx, "Only cycle managers can add participants.");
        ReviewCycle cycle = findCycle(id, tenantId);
        if (!CycleStage.SELF.equals(cycle.getStage())) {
            throw PerformanceAccess.conflict("Participants can only be added before the self-assessment stage closes.");
        }
        if (body == null) {
            throw PerformanceAccess.validation("Participant details are required.");
        }
        String employeeId = PerformanceAccess.requireText(body.employeeId(), "Participant employee id is required.");
        String reviewerId = PerformanceAccess.blankToNull(body.reviewerId());
        if (reviewerId != null && reviewerId.equals(employeeId)) {
            throw PerformanceAccess.validation("A participant cannot be their own reviewer.");
        }
        validateDirectory(tenantId, employeeId, reviewerId);
        Optional<CycleParticipant> existing =
                participantRepository.findByTenantIdAndCycleIdAndEmployeeId(tenantId, cycle.getId(), employeeId);
        if (existing != null && existing.isPresent()) {
            throw PerformanceAccess.conflict("This employee is already a participant in the cycle.");
        }
        CycleParticipant participant = new CycleParticipant();
        participant.setTenantId(tenantId);
        participant.setCycleId(cycle.getId());
        participant.setEmployeeId(employeeId);
        participant.setReviewerId(reviewerId);
        participant.setStage(CycleStage.SELF);
        participantRepository.save(participant);
        return getCycle(ctx, cycle.getId());
    }

    // ------------------------------------------------------------------
    // Detail
    // ------------------------------------------------------------------

    @Override
    public ReviewCycleDetailDTO getCycle(ReviewActorContext ctx, String id) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        ReviewCycle cycle = findCycle(id, tenantId);
        List<CycleParticipant> parts =
                nullToEmpty(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc(tenantId, cycle.getId()));
        List<CycleParticipant> mine = filterByCycle(myParticipantRows(ctx, tenantId), cycle.getId());
        List<CycleParticipant> reviewing = filterByCycle(myReviewerRows(ctx, tenantId), cycle.getId());
        boolean pendingFeedback = myPendingFeedback(ctx, tenantId).stream()
                .anyMatch(f -> cycle.getId().equals(f.getCycleId()));
        if (!isVisible(ctx, mine, reviewing, pendingFeedback)) {
            throw PerformanceAccess.forbidden("You are not a participant in this review cycle.");
        }
        Placement placement = placement(cycle, parts, mine, reviewing, pendingFeedback, ctx);
        ReviewCycleDTO cycleDto = toCycleDTO(cycle, parts, placement, templateName(tenantId, cycle.getTemplateId()));

        Map<String, String> names = names(tenantId, participantEmployeeIds(parts));
        List<CycleParticipantDTO> rows = new ArrayList<>();
        for (CycleParticipant participant : parts) {
            if (participant != null) {
                rows.add(toParticipantDTO(cycle, participant, ctx, names));
            }
        }

        boolean manage = PerformanceAccess.canManage(ctx);
        String next = CycleStage.next(cycle.getStage());
        String blocked = advanceBlockedReason(cycle, parts);
        CycleActionStateDTO actions = new CycleActionStateDTO(
                manage,
                manage && next != null && blocked == null,
                cycle.getStage(),
                next,
                // Missing-submission counts are HR's planning data; participants
                // only need their own stage.
                manage ? blocked : null);
        return new ReviewCycleDetailDTO(cycleDto, rows, actions);
    }

    // ------------------------------------------------------------------
    // Advance
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public ReviewCycleDetailDTO advanceCycle(ReviewActorContext ctx, String id) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx, "Only cycle managers can advance a review cycle.");
        ReviewCycle cycle = findCycle(id, tenantId);
        String next = CycleStage.next(cycle.getStage());
        if (next == null) {
            throw PerformanceAccess.conflict("This cycle is already closed.");
        }
        List<CycleParticipant> parts =
                nullToEmpty(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc(tenantId, cycle.getId()));
        String blocked = advanceBlockedReason(cycle, parts);
        if (blocked != null) {
            throw PerformanceAccess.conflict("Cannot advance to " + next + ": " + blocked);
        }
        if (CycleStage.SHARE.equals(next)) {
            // Calibration closes: freeze the final rating from the calibrated
            // (or manager) rating. Never overwritten once shared.
            for (CycleParticipant participant : parts) {
                if (participant != null && participant.getSharedAt() == null) {
                    Double finalRating = participant.getCalibratedRating() != null
                            ? participant.getCalibratedRating() : participant.getManagerRating();
                    participant.setFinalRating(finalRating);
                    participantRepository.save(participant);
                }
            }
        }
        cycle.setStage(next);
        if (CycleStage.CLOSED.equals(next)) {
            cycle.setStatus(STATUS_COMPLETED);
        }
        for (CycleParticipant participant : parts) {
            if (participant != null && !CycleStage.DONE.equals(participant.getStage())) {
                participant.setStage(CycleStage.CLOSED.equals(next) ? CycleStage.DONE : next);
                participantRepository.save(participant);
            }
        }
        cycleRepository.save(cycle);
        return getCycle(ctx, cycle.getId());
    }

    // ------------------------------------------------------------------
    // Stage-locked wizard actions
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public ReviewCycleDetailDTO submitStage(ReviewActorContext ctx, String id, CycleStageSubmitRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        ReviewCycle cycle = findCycle(id, tenantId);
        if (body == null || PerformanceAccess.blankToNull(body.action()) == null) {
            throw PerformanceAccess.validation("A cycle action is required.");
        }
        String action = body.action().trim().toLowerCase(java.util.Locale.ROOT);
        CycleParticipant participant = resolveParticipant(cycle, ctx, action, body.participantId());

        switch (action) {
            case "submit_self" -> {
                requireStage(cycle, CycleStage.SELF);
                if (!PerformanceAccess.isMe(ctx, participant.getEmployeeId())) {
                    throw PerformanceAccess.forbidden("Only the employee can submit their self assessment.");
                }
                participant.setSelfRating(PerformanceAccess.requireRating(body.rating(),
                        "A rating between 1 and 5 is required."));
                participant.setSelfComment(comment(body.comment()));
            }
            case "submit_manager" -> {
                requireStage(cycle, CycleStage.MANAGER);
                requireReviewerOrManage(ctx, participant);
                participant.setManagerRating(PerformanceAccess.requireRating(body.rating(),
                        "A rating between 1 and 5 is required."));
                participant.setManagerComment(comment(body.comment()));
            }
            case "calibrate" -> {
                requireStage(cycle, CycleStage.CALIBRATION);
                requireManage(ctx, "Only cycle managers can calibrate ratings.");
                participant.setCalibratedRating(PerformanceAccess.requireRating(body.rating(),
                        "A rating between 1 and 5 is required."));
                if (body.potentialRating() != null) {
                    participant.setPotentialRating(body.potentialRating());
                }
            }
            case "share" -> {
                requireStage(cycle, CycleStage.SHARE);
                requireReviewerOrManage(ctx, participant);
                if (participant.getFinalRating() == null) {
                    throw PerformanceAccess.conflict("Set a final rating before sharing this review.");
                }
                if (participant.getSharedAt() != null) {
                    throw PerformanceAccess.conflict("This review has already been shared.");
                }
                participant.setSharedAt(Instant.now());
                participant.setStage(CycleStage.ACKNOWLEDGE);
            }
            case "acknowledge" -> {
                requireStage(cycle, CycleStage.ACKNOWLEDGE);
                if (!PerformanceAccess.isMe(ctx, participant.getEmployeeId())) {
                    throw PerformanceAccess.forbidden("Only the employee can acknowledge their review.");
                }
                if (participant.getSharedAt() == null) {
                    throw PerformanceAccess.conflict("This review has not been shared yet.");
                }
                if (participant.getAcknowledgedAt() != null) {
                    throw PerformanceAccess.conflict("This review has already been acknowledged.");
                }
                participant.setAcknowledgedAt(Instant.now());
                participant.setStage(CycleStage.DONE);
            }
            default -> throw PerformanceAccess.validation("Unknown cycle action: " + body.action());
        }
        participantRepository.save(participant);
        return getCycle(ctx, cycle.getId());
    }

    // ------------------------------------------------------------------
    // Calibration / 9-box / forced distribution / hikes
    // ------------------------------------------------------------------

    @Override
    public CalibrationViewDTO getCalibration(ReviewActorContext ctx, String id) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx, "Only cycle managers can view calibration.");
        ReviewCycle cycle = findCycle(id, tenantId);
        List<CycleParticipant> parts =
                nullToEmpty(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc(tenantId, cycle.getId()));
        Map<String, String> names = names(tenantId, participantEmployeeIds(parts));

        List<CalibrationRowDTO> rows = new ArrayList<>();
        List<Double> effective = new ArrayList<>();
        for (CycleParticipant participant : parts) {
            if (participant == null) {
                continue;
            }
            Double rating = effectiveRating(participant);
            if (rating != null) {
                effective.add(rating);
            }
            rows.add(new CalibrationRowDTO(
                    participant.getId(),
                    participant.getEmployeeId(),
                    names.get(participant.getEmployeeId()),
                    names.get(participant.getReviewerId()),
                    participant.getManagerRating(),
                    participant.getCalibratedRating(),
                    participant.getFinalRating(),
                    participant.getPotentialRating()));
        }
        return new CalibrationViewDTO(cycle.getId(), cycle.getName(), cycle.getStage(), parts.size(),
                rows, distribution(effective), nineBox(parts, names));
    }

    @Override
    public ForcedDistributionSuggestionDTO previewForcedDistribution(ReviewActorContext ctx, String id,
                                                                     ForcedDistributionRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx, "Only cycle managers can normalise ratings.");
        ReviewCycle cycle = findCycle(id, tenantId);
        if (body == null || body.bands() == null || body.bands().isEmpty()) {
            throw PerformanceAccess.validation("At least one distribution band is required.");
        }
        int totalPct = 0;
        Set<Double> seen = new HashSet<>();
        for (ForcedDistributionBandDTO band : body.bands()) {
            if (band == null || band.rating() == null || band.percent() == null) {
                throw PerformanceAccess.validation("Each band needs a rating and a percent.");
            }
            if (band.rating() < 1d || band.rating() > 5d) {
                throw PerformanceAccess.validation("Band ratings must be between 1 and 5.");
            }
            if (!seen.add(band.rating())) {
                throw PerformanceAccess.validation("Duplicate band rating: " + band.rating());
            }
            totalPct += band.percent();
        }
        if (Math.abs(totalPct - 100) > 1) {
            throw PerformanceAccess.validation("Band percentages must add up to 100.");
        }

        List<CycleParticipant> parts =
                nullToEmpty(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc(tenantId, cycle.getId()));
        Map<String, String> names = names(tenantId, participantEmployeeIds(parts));
        List<CycleParticipant> rated = new ArrayList<>();
        for (CycleParticipant participant : parts) {
            if (participant != null && effectiveRating(participant) != null) {
                rated.add(participant);
            }
        }
        if (rated.isEmpty()) {
            throw PerformanceAccess.validation("No participant has a rating to normalise yet.");
        }
        // Rank by current effective rating desc, then name/id for a stable,
        // reproducible assignment.
        rated.sort(Comparator
                .comparing((CycleParticipant p) -> effectiveRating(p),
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(p -> names.getOrDefault(p.getEmployeeId(), ""))
                .thenComparing(CycleParticipant::getId));

        List<ForcedDistributionBandDTO> bands = new ArrayList<>(body.bands());
        bands.sort(Comparator.comparing(ForcedDistributionBandDTO::rating, Comparator.reverseOrder()));
        int[] quota = quotas(rated.size(), bands);

        List<ForcedDistributionRowDTO> rows = new ArrayList<>();
        int index = 0;
        for (int bandIndex = 0; bandIndex < bands.size(); bandIndex++) {
            ForcedDistributionBandDTO band = bands.get(bandIndex);
            for (int i = 0; i < quota[bandIndex] && index < rated.size(); i++, index++) {
                CycleParticipant participant = rated.get(index);
                rows.add(new ForcedDistributionRowDTO(
                        participant.getId(),
                        names.get(participant.getEmployeeId()),
                        effectiveRating(participant),
                        band.rating()));
            }
        }
        return new ForcedDistributionSuggestionDTO(rows,
                "Preview only — apply a suggestion from the calibration table. Quotas use largest remainders.");
    }

    @Override
    public List<HikeRecommendationDTO> hikeRecommendations(ReviewActorContext ctx, String id) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        requireManage(ctx, "Only cycle managers can view hike recommendations.");
        ReviewCycle cycle = findCycle(id, tenantId);
        List<CycleParticipant> parts =
                nullToEmpty(participantRepository.findByTenantIdAndCycleIdOrderByCreatedAtAsc(tenantId, cycle.getId()));
        Map<String, String> names = names(tenantId, participantEmployeeIds(parts));
        List<HikeRecommendationDTO> out = new ArrayList<>();
        for (CycleParticipant participant : parts) {
            if (participant == null) {
                continue;
            }
            Double rating = effectiveRating(participant);
            if (rating == null) {
                continue;
            }
            HikeBand band = hikeBand(rating);
            out.add(new HikeRecommendationDTO(
                    participant.getId(),
                    participant.getEmployeeId(),
                    names.get(participant.getEmployeeId()),
                    rating,
                    band.percent(),
                    band.label()));
        }
        out.sort(Comparator.comparing(HikeRecommendationDTO::recommendedPct,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return out;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Live participant + active reviewer through the directory port (null-safe for legacy tests). */
    private void validateDirectory(String tenantId, String employeeId, String reviewerId) {
        if (directoryPort == null) {
            return;
        }
        if (!directoryPort.isLiveEmployee(tenantId, employeeId)) {
            throw new com.workzenhr.common.BusinessException("EMPLOYEE_NOT_FOUND", 404, "Employee not found.");
        }
        if (reviewerId != null && !directoryPort.isActiveEmployee(tenantId, reviewerId)) {
            throw new com.workzenhr.common.BusinessException("REVIEWER_NOT_FOUND", 404, "Reviewer not found.");
        }
    }

    private ReviewCycle findCycle(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw PerformanceAccess.notFound("Review cycle not found.");
        }
        Optional<ReviewCycle> found = cycleRepository.findByIdAndTenantId(id, tenantId);
        if (found == null || found.isEmpty()) {
            throw PerformanceAccess.notFound("Review cycle not found.");
        }
        return found.get();
    }

    private AppraisalTemplate findTemplate(String id, String tenantId) {
        Optional<AppraisalTemplate> found = templateRepository.findByIdAndTenantId(id, tenantId);
        if (found == null || found.isEmpty()) {
            throw PerformanceAccess.notFound("Appraisal template not found.");
        }
        return found.get();
    }

    private String templateName(String tenantId, String templateId) {
        Optional<AppraisalTemplate> found = templateRepository.findByIdAndTenantId(templateId, tenantId);
        return found == null || found.isEmpty() ? null : found.get().getName();
    }

    private CycleParticipant resolveParticipant(ReviewCycle cycle, ReviewActorContext ctx, String action,
                                                String participantId) {
        String tenantId = cycle.getTenantId();
        String requestedId = PerformanceAccess.blankToNull(participantId);
        if (requestedId != null) {
            Optional<CycleParticipant> found = participantRepository.findByIdAndTenantId(requestedId, tenantId);
            if (found == null || found.isEmpty() || !cycle.getId().equals(found.get().getCycleId())) {
                throw PerformanceAccess.notFound("Cycle participant not found.");
            }
            return found.get();
        }
        if (("submit_self".equals(action) || "acknowledge".equals(action))
                && ctx != null && ctx.employeeId() != null && !ctx.employeeId().isBlank()) {
            Optional<CycleParticipant> found =
                    participantRepository.findByTenantIdAndCycleIdAndEmployeeId(tenantId, cycle.getId(), ctx.employeeId());
            if (found != null && found.isPresent()) {
                return found.get();
            }
        }
        throw PerformanceAccess.validation("participantId is required for this action.");
    }

    private static void requireStage(ReviewCycle cycle, String expected) {
        if (!expected.equals(cycle.getStage())) {
            throw PerformanceAccess.conflict("This action is only available in the " + expected
                    + " stage (current stage: " + cycle.getStage() + ").");
        }
    }

    private static void requireManage(ReviewActorContext ctx, String message) {
        if (!PerformanceAccess.canManage(ctx)) {
            throw PerformanceAccess.forbidden(message);
        }
    }

    private static void requireReviewerOrManage(ReviewActorContext ctx, CycleParticipant participant) {
        if (!PerformanceAccess.canManage(ctx) && !PerformanceAccess.isMe(ctx, participant.getReviewerId())) {
            throw PerformanceAccess.forbidden("Only the assigned reviewer or a cycle manager can do this.");
        }
    }

    private String advanceBlockedReason(ReviewCycle cycle, List<CycleParticipant> parts) {
        String stage = cycle.getStage();
        String next = CycleStage.next(stage);
        if (next == null) {
            return "The cycle is closed.";
        }
        int missingSelf = count(parts, p -> p.getSelfRating() == null);
        int missingManager = count(parts, p -> p.getManagerRating() == null);
        int missingShared = count(parts, p -> p.getSharedAt() == null);
        int missingAck = count(parts, p -> p.getAcknowledgedAt() == null);
        if (CycleStage.SELF.equals(stage) && missingSelf > 0) {
            return missingSelf + " participant(s) have not submitted their self assessment.";
        }
        if (CycleStage.MANAGER.equals(stage) && missingManager > 0) {
            return missingManager + " participant(s) have no manager review yet.";
        }
        if (CycleStage.SHARE.equals(stage) && missingShared > 0) {
            return missingShared + " participant(s) have not had their review shared.";
        }
        if (CycleStage.ACKNOWLEDGE.equals(stage) && missingAck > 0) {
            return missingAck + " participant(s) have not acknowledged their review.";
        }
        return null;
    }

    private static int count(List<CycleParticipant> parts, java.util.function.Predicate<CycleParticipant> test) {
        int n = 0;
        for (CycleParticipant p : parts) {
            if (p != null && test.test(p)) {
                n++;
            }
        }
        return n;
    }

    private ReviewCycleDTO toCycleDTO(ReviewCycle cycle, List<CycleParticipant> parts, Placement placement,
                                      String templateName) {
        int participants = parts.size();
        int selfDone = count(parts, p -> p.getSelfRating() != null);
        int managerDone = count(parts, p -> p.getManagerRating() != null);
        int calibrated = count(parts, p -> p.getCalibratedRating() != null);
        int shared = count(parts, p -> p.getSharedAt() != null);
        int acknowledged = count(parts, p -> p.getAcknowledgedAt() != null);
        int milestones = participants * 4;
        int done = selfDone + managerDone + shared + acknowledged;
        int completionPct = milestones == 0 ? 0 : (int) Math.round(done * 100d / milestones);
        return new ReviewCycleDTO(
                cycle.getId(),
                cycle.getName(),
                cycle.getTemplateId(),
                templateName,
                cycle.getPeriodStart(),
                cycle.getPeriodEnd(),
                cycle.getStage(),
                cycle.getStatus(),
                participants,
                selfDone,
                managerDone,
                calibrated,
                shared,
                acknowledged,
                completionPct,
                placement.stage(),
                placement.role(),
                cycle.getSelfDueDate(),
                cycle.getManagerDueDate(),
                cycle.getCalibrationDueDate(),
                cycle.getShareDueDate(),
                cycle.getAcknowledgeDueDate(),
                cycle.getCreatedAt() == null ? null : ISO.format(cycle.getCreatedAt()));
    }

    /**
     * Per-caller masking of one participant row. The employee's manager
     * rating, calibrated rating and final rating stay hidden until the
     * review is shared; calibrated/potential stay HR-only forever.
     */
    private CycleParticipantDTO toParticipantDTO(ReviewCycle cycle, CycleParticipant p, ReviewActorContext ctx,
                                                 Map<String, String> names) {
        boolean manage = PerformanceAccess.canManage(ctx);
        boolean readAll = PerformanceAccess.canReadAll(ctx);
        boolean isEmployee = PerformanceAccess.isMe(ctx, p.getEmployeeId());
        boolean isReviewer = PerformanceAccess.isMe(ctx, p.getReviewerId());
        boolean privileged = manage || readAll;
        boolean shared = p.getSharedAt() != null;

        boolean showManager = privileged || isReviewer || shared;
        boolean showFinal = privileged || isReviewer || shared;
        boolean showCalibration = manage;

        String stage = cycle.getStage();
        boolean canSubmitSelf = CycleStage.SELF.equals(stage) && isEmployee;
        boolean canSubmitManager = CycleStage.MANAGER.equals(stage) && (isReviewer || manage);
        boolean canCalibrate = CycleStage.CALIBRATION.equals(stage) && manage;
        boolean canShare = CycleStage.SHARE.equals(stage) && (isReviewer || manage) && p.getFinalRating() != null;
        boolean canAcknowledge = CycleStage.ACKNOWLEDGE.equals(stage) && isEmployee && shared;

        return new CycleParticipantDTO(
                p.getId(),
                p.getEmployeeId(),
                names.get(p.getEmployeeId()),
                p.getReviewerId(),
                names.get(p.getReviewerId()),
                p.getStage(),
                showCalibration ? p.getPotentialRating() : null,
                p.getSelfRating(),
                p.getSelfComment(),
                showManager ? p.getManagerRating() : null,
                showManager ? p.getManagerComment() : null,
                showCalibration ? p.getCalibratedRating() : null,
                showFinal ? p.getFinalRating() : null,
                p.getSharedAt() == null ? null : ISO.format(p.getSharedAt()),
                p.getAcknowledgedAt() == null ? null : ISO.format(p.getAcknowledgedAt()),
                canSubmitSelf,
                canSubmitManager,
                canCalibrate,
                canShare,
                canAcknowledge);
    }

    private Placement placement(ReviewCycle cycle, List<CycleParticipant> parts, List<CycleParticipant> mine,
                                List<CycleParticipant> reviewing, boolean pendingFeedback, ReviewActorContext ctx) {
        if (PerformanceAccess.canManage(ctx)) {
            return new Placement(cycle.getStage(), "HR");
        }
        CycleParticipant own = mine.isEmpty() ? null : mine.get(0);
        if (own != null) {
            return new Placement(employeeStage(cycle, own), "EMPLOYEE");
        }
        if (!reviewing.isEmpty()) {
            boolean managerPending = reviewing.stream().anyMatch(p -> p.getManagerRating() == null);
            boolean sharePending = reviewing.stream().anyMatch(p -> p.getSharedAt() == null);
            String stage;
            if (CycleStage.MANAGER.equals(cycle.getStage()) && managerPending) {
                stage = CycleStage.MANAGER;
            } else if (CycleStage.SHARE.equals(cycle.getStage()) && sharePending) {
                stage = CycleStage.SHARE;
            } else {
                stage = cycle.getStage();
            }
            return new Placement(stage, "REVIEWER");
        }
        if (pendingFeedback) {
            return new Placement("FEEDBACK", "RATER");
        }
        if (PerformanceAccess.canReadAll(ctx)) {
            return new Placement(cycle.getStage(), "VIEWER");
        }
        return new Placement(cycle.getStage(), null);
    }

    private static String employeeStage(ReviewCycle cycle, CycleParticipant own) {
        String stage = cycle.getStage();
        if (CycleStage.SHARE.equals(stage)) {
            return own.getSharedAt() != null ? CycleStage.ACKNOWLEDGE : CycleStage.SHARE;
        }
        if (CycleStage.ACKNOWLEDGE.equals(stage)) {
            return own.getAcknowledgedAt() != null ? CycleStage.DONE : CycleStage.ACKNOWLEDGE;
        }
        if (CycleStage.CLOSED.equals(stage)) {
            return CycleStage.DONE;
        }
        return stage;
    }

    private boolean isVisible(ReviewActorContext ctx, List<CycleParticipant> mine, List<CycleParticipant> reviewing,
                              boolean pendingFeedback) {
        return PerformanceAccess.canManage(ctx) || PerformanceAccess.canReadAll(ctx)
                || !mine.isEmpty() || !reviewing.isEmpty() || pendingFeedback;
    }

    private List<CycleParticipant> myParticipantRows(ReviewActorContext ctx, String tenantId) {
        if (ctx == null || ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            return List.of();
        }
        return nullToEmpty(participantRepository.findByTenantIdAndEmployeeId(tenantId, ctx.employeeId()));
    }

    private List<CycleParticipant> myReviewerRows(ReviewActorContext ctx, String tenantId) {
        if (ctx == null || ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            return List.of();
        }
        return nullToEmpty(participantRepository.findByTenantIdAndReviewerId(tenantId, ctx.employeeId()));
    }

    private List<Feedback360> myPendingFeedback(ReviewActorContext ctx, String tenantId) {
        if (ctx == null || ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            return List.of();
        }
        return nullToEmpty(feedbackRepository.findByTenantIdAndRaterEmployeeIdAndStatusOrderByCreatedAtAsc(
                tenantId, ctx.employeeId(), PENDING));
    }

    private static List<CycleParticipant> filterByCycle(List<CycleParticipant> rows, String cycleId) {
        List<CycleParticipant> out = new ArrayList<>();
        for (CycleParticipant row : rows) {
            if (row != null && cycleId.equals(row.getCycleId())) {
                out.add(row);
            }
        }
        return out;
    }

    private Map<String, String> names(String tenantId, Collection<String> ids) {
        if (directoryPort == null || ids == null || ids.isEmpty()) {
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

    private static List<String> participantEmployeeIds(List<CycleParticipant> parts) {
        Set<String> ids = new java.util.LinkedHashSet<>();
        for (CycleParticipant p : parts) {
            if (p != null) {
                if (p.getEmployeeId() != null) {
                    ids.add(p.getEmployeeId());
                }
                if (p.getReviewerId() != null) {
                    ids.add(p.getReviewerId());
                }
            }
        }
        return new ArrayList<>(ids);
    }

    static Double effectiveRating(CycleParticipant p) {
        if (p == null) {
            return null;
        }
        if (p.getFinalRating() != null) {
            return p.getFinalRating();
        }
        if (p.getCalibratedRating() != null) {
            return p.getCalibratedRating();
        }
        if (p.getManagerRating() != null) {
            return p.getManagerRating();
        }
        return p.getSelfRating();
    }

    static List<RatingBucketDTO> distribution(List<Double> ratings) {
        double[][] ranges = {{1d, 2d}, {2d, 3d}, {3d, 4d}, {4d, 5d}, {5d, 5.0001d}};
        String[] labels = {"1.0–1.9", "2.0–2.9", "3.0–3.9", "4.0–4.9", "5.0"};
        List<RatingBucketDTO> out = new ArrayList<>();
        int total = ratings == null ? 0 : ratings.size();
        for (int i = 0; i < ranges.length; i++) {
            int count = 0;
            if (ratings != null) {
                for (Double rating : ratings) {
                    if (rating != null && rating >= ranges[i][0] && rating < ranges[i][1]) {
                        count++;
                    }
                }
            }
            double pct = total == 0 ? 0 : Math.round(count * 1000d / total) / 10d;
            out.add(new RatingBucketDTO(labels[i], ranges[i][0], ranges[i][1], count, pct));
        }
        return out;
    }

    static List<NineBoxCellDTO> nineBox(List<CycleParticipant> parts, Map<String, String> names) {
        String[][] labels = {
                {"Underperformer", "Inconsistent", "Enigma"},
                {"Workhorse", "Core player", "High potential"},
                {"Expert", "High performer", "Star"},
        };
        Map<String, List<String>> cellNames = new LinkedHashMap<>();
        for (int performance = 1; performance <= 3; performance++) {
            for (int potential = 1; potential <= 3; potential++) {
                cellNames.put(performance + ":" + potential, new ArrayList<>());
            }
        }
        for (CycleParticipant p : parts) {
            if (p == null || p.getPotentialRating() == null) {
                continue;
            }
            Double rating = effectiveRating(p);
            if (rating == null) {
                continue;
            }
            int performance = rating < 3d ? 1 : rating < 4d ? 2 : 3;
            int potential = Math.max(1, Math.min(3, p.getPotentialRating()));
            cellNames.get(performance + ":" + potential)
                    .add(names.getOrDefault(p.getEmployeeId(), p.getEmployeeId()));
        }
        List<NineBoxCellDTO> out = new ArrayList<>();
        for (int potential = 3; potential >= 1; potential--) {
            for (int performance = 1; performance <= 3; performance++) {
                List<String> namesInCell = cellNames.get(performance + ":" + potential);
                namesInCell.sort(String::compareTo);
                out.add(new NineBoxCellDTO(performance, potential,
                        labels[performance - 1][potential - 1], namesInCell));
            }
        }
        return out;
    }

    private static int[] quotas(int total, List<ForcedDistributionBandDTO> bands) {
        int[] counts = new int[bands.size()];
        double[] remainders = new double[bands.size()];
        int assigned = 0;
        for (int i = 0; i < bands.size(); i++) {
            double exact = total * (bands.get(i).percent() == null ? 0 : bands.get(i).percent()) / 100d;
            counts[i] = (int) Math.floor(exact);
            remainders[i] = exact - counts[i];
            assigned += counts[i];
        }
        while (assigned < total) {
            int best = 0;
            for (int i = 1; i < bands.size(); i++) {
                if (remainders[i] > remainders[best]) {
                    best = i;
                }
            }
            counts[best]++;
            remainders[best] = -1;
            assigned++;
        }
        return counts;
    }

    record HikeBand(Integer percent, String label) {
    }

    static HikeBand hikeBand(double rating) {
        if (rating >= 4.5d) {
            return new HikeBand(15, "Exceptional");
        }
        if (rating >= 4d) {
            return new HikeBand(10, "Exceeds expectations");
        }
        if (rating >= 3.5d) {
            return new HikeBand(7, "Strong");
        }
        if (rating >= 3d) {
            return new HikeBand(4, "Meets expectations");
        }
        return new HikeBand(0, "Below expectations");
    }

    private static String requireDate(String value, String label) {
        String date = PerformanceAccess.requireText(value, label + " is required.");
        if (!date.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            throw PerformanceAccess.validation(label + " must be YYYY-MM-DD.");
        }
        return date;
    }

    private static String comment(String raw) {
        String comment = PerformanceAccess.blankToNull(raw);
        if (comment != null && comment.length() > 2000) {
            throw PerformanceAccess.validation("Comment must be at most 2000 characters.");
        }
        return comment;
    }

    private static <T> List<T> nullToEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record Placement(String stage, String role) {
    }
}
