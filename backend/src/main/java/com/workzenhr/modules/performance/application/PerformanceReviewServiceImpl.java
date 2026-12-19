package com.workzenhr.modules.performance.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.performance.domain.PerformanceReview;
import com.workzenhr.modules.performance.infrastructure.PerformanceReviewRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Implementation of {@link PerformanceReviewService} — port of TS
 * {@code services/review-{query,create,patch}.service.server.ts} plus the
 * DTO mapper in {@code review-dto.server.ts}.
 *
 * <p>Mirrored TS rules:
 * <ul>
 *   <li>List: {@code pending} needs {@code performance:write} and returns
 *       only DRAFT/IN_PROGRESS reviews where the caller is the reviewer
 *       (an explicit DRAFT/IN_PROGRESS status narrows to that one;
 *       anything else widens to the draft-like pair); {@code all} needs
 *       {@code performance:read_all}; {@code mine} is reviews about the
 *       caller, hiding the reviewer's working papers — DRAFT/IN_PROGRESS
 *       yield an empty page and the default window is
 *       SUBMITTED/ACKNOWLEDGED. No employee profile → empty page. Optional
 *       cycle filter throughout; rows newest first.</li>
 *   <li>Create: {@code periodEnd >= periodStart} (zod refine, string
 *       compare of {@code YYYY-MM-DD}) is enforced first; reviewer must
 *       differ from the employee ({@code REVIEWER_SAME_AS_EMPLOYEE} 422);
 *       one review per employee per cycle ({@code DUPLICATE_REVIEW} 409);
 *       new reviews start {@code IN_PROGRESS} (TS create value, not the
 *       Prisma default). Ratings/{@code overallRating} start null — TS
 *       computes no overall score; the reviewer supplies it on patch.</li>
 *   <li>Patch state machine: non-participants (reviewer, employee, or a
 *       {@code performance:manage_cycles} holder) get 403. Reviewer fields
 *       (ratings/overall/strengths/improvements) — reviewer or
 *       manage_cycles only, DRAFT/IN_PROGRESS only; ratings are merged
 *       into the stored JSON ({@code {...stored, ...patch}}, non-null
 *       patch entries win, unknown stored keys preserved). Employee
 *       comment — employee only, SUBMITTED window only.
 *       {@code action=submit} — reviewer/manage_cycles, DRAFT/IN_PROGRESS
 *       only, and requires an overall rating or ≥1 category rating
 *       ({@code EMPTY_REVIEW} 422) counting this patch plus previously
 *       saved ratings; sets {@code SUBMITTED} + {@code submittedAt}.
 *       {@code action=acknowledge} — employee only, SUBMITTED only; sets
 *       {@code ACKNOWLEDGED} + {@code acknowledgedAt}. Invalid transitions
 *       are 409 {@link ErrorCodes#CONFLICT} (TS {@code INVALID_STATE}); an
 *       empty patch is {@code NO_CHANGES} 400. There are no separate
 *       submit/finalize endpoints in TS — both transitions ride the patch
 *       {@code action} field.</li>
 * </ul>
 *
 * <p>Error codes: NOT_FOUND (404, TS {@code REVIEW_NOT_FOUND}), FORBIDDEN
 * (403) and CONFLICT (409, invalid transitions) use {@link ErrorCodes};
 * TS-specific codes are preserved verbatim ({@code DUPLICATE_REVIEW} 409,
 * {@code REVIEWER_SAME_AS_EMPLOYEE} 422, {@code EMPTY_REVIEW} 422,
 * {@code NO_CHANGES} 400, {@code EMPLOYEE_NOT_FOUND} 404,
 * {@code REVIEWER_NOT_FOUND} 404). On create, the employee must be live
 * (non-deleted) in the tenant and the reviewer (when set) must be an active
 * employee of the tenant, resolved through the directory port.
 *
 * <p>Deferred (cross-module, documented — not faked):
 * {@code employeeName}/{@code employeeCode}/{@code reviewerName}
 * enrichment (employees-module join — DTO fields stay null, never
 * fabricated); reviewee/reviewer
 * notifications; tenant audits
 * ({@code performance.review_created/submitted/acknowledged/updated});
 * and the TS route-level feature/maintenance gates plus the
 * {@code performance:manage_cycles} create gate (HTTP layer). There is
 * no TS get-by-id review operation: the tenant-scoped find inside patch
 * is the only single-review read (404 {@code "Review not found."}), and
 * another employee patching someone else's review is a participant-check
 * 403 — exactly the TS semantics.
 */
@Service
@Transactional(readOnly = true)
public class PerformanceReviewServiceImpl implements PerformanceReviewService {

    private static final String PERM_MANAGE_CYCLES = "performance:manage_cycles";

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    private static final String STATUS_SUBMITTED = "SUBMITTED";
    private static final String STATUS_ACKNOWLEDGED = "ACKNOWLEDGED";
    private static final Set<String> STATUSES = Set.of(
            STATUS_DRAFT, STATUS_IN_PROGRESS, STATUS_SUBMITTED, STATUS_ACKNOWLEDGED);

    private final PerformanceReviewRepository reviewRepository;
    private final com.workzenhr.platform.tenant.EmployeeDirectoryPort directoryPort;
    private final PerformanceReviewDtoMapper dtoMapper;
    private final PerformanceReviewListQueries listQueries;

    public PerformanceReviewServiceImpl(PerformanceReviewRepository reviewRepository) {
        this(reviewRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PerformanceReviewServiceImpl(PerformanceReviewRepository reviewRepository,
                                        com.workzenhr.platform.tenant.EmployeeDirectoryPort directoryPort) {
        this.reviewRepository = reviewRepository;
        this.directoryPort = directoryPort;
        this.dtoMapper = new PerformanceReviewDtoMapper(directoryPort);
        this.listQueries = new PerformanceReviewListQueries(reviewRepository);
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Override
    public PerformanceReviewListResponseDTO listReviews(ReviewActorContext ctx,
                                                        PerformanceReviewListQueryDTO query) {
        String tenantId = PerformanceReviewSupport.requireTenant(ctx);
        String scope = PerformanceReviewSupport.normalizeScope(query == null ? null : query.scope());
        int page = PerformanceReviewSupport.normalizePage(query == null ? 0 : query.page());
        int pageSize = PerformanceReviewSupport.normalizePageSize(query == null ? 0 : query.pageSize());
        String cycle = PerformanceReviewSupport.blankToNull(query == null ? null : query.cycle());
        String status = PerformanceReviewSupport.blankToNull(query == null ? null : query.status());
        if (status != null && !STATUSES.contains(status)) {
            throw PerformanceReviewSupport.validation("Unknown review status: " + status);
        }

        PageRequest pageable = PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<PerformanceReview> result = listQueries.find(ctx, tenantId, scope, cycle, status, pageable);

        if (result == null) {
            result = new PageImpl<>(List.of(), pageable, 0);
        }
        List<PerformanceReviewDTO> rows = new ArrayList<>();
        if (result.getContent() != null) {
            for (PerformanceReview review : result.getContent()) {
                if (review != null) {
                    rows.add(toDTOWithNames(review));
                }
            }
        }
        return new PerformanceReviewListResponseDTO(rows, result.getTotalElements(), page, pageSize);
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public PerformanceReviewDTO createReview(ReviewActorContext ctx, PerformanceReviewCreateRequestDTO body) {
        String tenantId = PerformanceReviewSupport.requireTenant(ctx);
        if (body == null) {
            throw PerformanceReviewSupport.validation("Review details are required.");
        }
        PerformanceReviewValidation.ValidatedCreate validated = PerformanceReviewValidation.validateCreate(body);
        String employeeId = validated.employeeId();
        String cycleName = validated.cycleName();
        // Re-validate supplied employee/reviewer ids through the tenant-scoped
        // directory (deleted, inactive, stale and cross-tenant ids are rejected).
        if (directoryPort != null) {
            if (!directoryPort.isLiveEmployee(tenantId, employeeId)) {
                throw new BusinessException("EMPLOYEE_NOT_FOUND", 404, "Employee not found.");
            }
            if (validated.reviewerId() != null
                    && !directoryPort.isActiveEmployee(tenantId, validated.reviewerId())) {
                throw new BusinessException("REVIEWER_NOT_FOUND", 404, "Reviewer not found.");
            }
        }

        // One review per employee per cycle (TS duplicate-cycle guard).
        Optional<PerformanceReview> existing =
                reviewRepository.findByTenantIdAndEmployeeIdAndCycleName(tenantId, employeeId, cycleName);
        if (existing != null && existing.isPresent()) {
            throw new BusinessException("DUPLICATE_REVIEW", 409,
                    "A review for this employee already exists in the \"" + cycleName + "\" cycle.");
        }

        PerformanceReview review = new PerformanceReview();
        review.setTenantId(tenantId);
        review.setEmployeeId(employeeId);
        review.setReviewerId(validated.reviewerId());
        review.setCycleName(cycleName);
        review.setPeriodStart(validated.periodStart());
        review.setPeriodEnd(validated.periodEnd());
        review.setDueDate(validated.dueDate());
        review.setStatus(STATUS_IN_PROGRESS);

        PerformanceReview saved = reviewRepository.save(review);
        return toDTOWithNames(saved != null ? saved : review);
    }

    // ------------------------------------------------------------------
    // Patch (fields + submit / acknowledge actions)
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public PerformanceReviewDTO patchReview(ReviewActorContext ctx, String id,
                                            PerformanceReviewPatchRequestDTO body) {
        String tenantId = PerformanceReviewSupport.requireTenant(ctx);
        PerformanceReview review = findReview(id, tenantId);
        if (body == null) {
            body = new PerformanceReviewPatchRequestDTO(null, null, null, null, null, null);
        }
        PerformanceReviewValidation.validatePatchValues(body);

        boolean isReviewer = !PerformanceReviewSupport.isBlank(ctx.employeeId())
                && ctx.employeeId().equals(review.getReviewerId());
        boolean isEmployee = !PerformanceReviewSupport.isBlank(ctx.employeeId())
                && ctx.employeeId().equals(review.getEmployeeId());
        boolean canManage = PerformanceReviewSupport.hasPermission(ctx, PERM_MANAGE_CYCLES);

        boolean wantsReviewerFields = body.ratings() != null
                || body.overallRating() != null
                || body.strengths() != null
                || body.improvements() != null;
        boolean wantsEmployeeFields = body.employeeComment() != null;

        if (!isReviewer && !isEmployee && !canManage) {
            throw PerformanceReviewSupport.forbidden("You are not a participant in this review.");
        }

        boolean isDraftLike = STATUS_DRAFT.equals(review.getStatus())
                || STATUS_IN_PROGRESS.equals(review.getStatus());

        // Pending changes, applied only after every guard passes (TS
        // builds a data object, then persists once).
        String mergedRatingsJson = review.getRatings();
        Double newOverall = review.getOverallRating();
        String newStrengths = review.getStrengths();
        String newImprovements = review.getImprovements();
        String newEmployeeComment = review.getEmployeeComment();
        String newStatus = review.getStatus();
        Instant newSubmittedAt = review.getSubmittedAt();
        Instant newAcknowledgedAt = review.getAcknowledgedAt();
        boolean changed = false;

        if (wantsReviewerFields) {
            if (!isReviewer && !canManage) {
                throw PerformanceReviewSupport.forbidden("Only the reviewer can fill in review ratings.");
            }
            if (!isDraftLike) {
                throw PerformanceReviewSupport.conflict("Reviewer fields can only be edited while the review is DRAFT or IN_PROGRESS.");
            }
            if (body.ratings() != null) {
                mergedRatingsJson = ReviewRatingsPayload.serialize(
                        mergeRatings(review.getRatings(), body.ratings()));
            }
            if (body.overallRating() != null) {
                newOverall = body.overallRating();
            }
            if (body.strengths() != null) {
                newStrengths = body.strengths().trim();
            }
            if (body.improvements() != null) {
                newImprovements = body.improvements().trim();
            }
            changed = true;
        }

        if (wantsEmployeeFields) {
            if (!isEmployee) {
                throw PerformanceReviewSupport.forbidden("Only the reviewed employee can add a comment.");
            }
            // The comment is the employee's response to a submitted review:
            // allowed only in the SUBMITTED window (TS).
            if (!STATUS_SUBMITTED.equals(review.getStatus())) {
                throw PerformanceReviewSupport.conflict("Employee comment can only be edited while the review is SUBMITTED, "
                        + "before acknowledgement.");
            }
            newEmployeeComment = body.employeeComment().trim();
            changed = true;
        }

        String action = PerformanceReviewSupport.blankToNull(body.action());
        if (action != null) {
            action = action.toLowerCase(java.util.Locale.ROOT);
        }
        if ("submit".equals(action)) {
            if (!isReviewer && !canManage) {
                throw PerformanceReviewSupport.forbidden("Only the reviewer can submit this review.");
            }
            if (!isDraftLike) {
                throw PerformanceReviewSupport.conflict("Only DRAFT/IN_PROGRESS reviews can be submitted (current status: "
                        + review.getStatus() + ").");
            }
            // A submission must carry content: an overall rating or at
            // least one category rating (this patch or saved earlier).
            JsonNode effectiveRatings = body.ratings() != null
                    ? mergeRatings(review.getRatings(), body.ratings())
                    : ReviewRatingsPayload.parseTree(review.getRatings());
            Double effectiveOverall = body.overallRating() != null
                    ? body.overallRating() : review.getOverallRating();
            if (effectiveOverall == null && effectiveRatings.size() == 0) {
                throw new BusinessException("EMPTY_REVIEW", 422,
                        "Add an overall rating or at least one category rating before submitting.");
            }
            newStatus = STATUS_SUBMITTED;
            newSubmittedAt = Instant.now();
            changed = true;
        } else if ("acknowledge".equals(action)) {
            if (!isEmployee) {
                throw PerformanceReviewSupport.forbidden("Only the reviewed employee can acknowledge this review.");
            }
            if (!STATUS_SUBMITTED.equals(review.getStatus())) {
                throw PerformanceReviewSupport.conflict("Only SUBMITTED reviews can be acknowledged (current status: "
                        + review.getStatus() + ").");
            }
            newStatus = STATUS_ACKNOWLEDGED;
            newAcknowledgedAt = Instant.now();
            changed = true;
        } else if (action != null) {
            throw PerformanceReviewSupport.validation("Unknown review action: " + body.action());
        }

        if (!changed) {
            throw new BusinessException("NO_CHANGES", 400, "Nothing to update.");
        }

        review.setRatings(mergedRatingsJson);
        review.setOverallRating(newOverall);
        review.setStrengths(newStrengths);
        review.setImprovements(newImprovements);
        review.setEmployeeComment(newEmployeeComment);
        review.setStatus(newStatus);
        review.setSubmittedAt(newSubmittedAt);
        review.setAcknowledgedAt(newAcknowledgedAt);

        PerformanceReview saved = reviewRepository.save(review);
        return toDTOWithNames(saved != null ? saved : review);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private PerformanceReview findReview(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Review not found.");
        }
        Optional<PerformanceReview> found = reviewRepository.findByIdAndTenantId(id, tenantId);
        if (found == null || found.isEmpty()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Review not found.");
        }
        return found.get();
    }

    /**
     * TS merge: {@code {...parse(stored), ...patch}} — patch entries that
     * are present (non-null here) win; unknown stored keys survive.
     */
    static ObjectNode mergeRatings(String storedJson, ReviewRatingsDTO patch) {
        return ReviewRatingsPayload.merge(storedJson, patch);
    }

    /**
     * Stored ratings JSON → typed DTO. TS returns {@code null} when no
     * JSON is stored, otherwise the parsed object ({} on parse failure →
     * an all-null {@link ReviewRatingsDTO} here). Unknown legacy keys are
     * dropped on read-back (documented in docs/modules/performance.md);
     * they survive in storage through {@link #mergeRatings}.
     */
    static ReviewRatingsDTO toRatingsDTO(String storedJson) {
        return ReviewRatingsPayload.toRatingsDTO(storedJson);
    }

    /**
     * employeeName/employeeCode/reviewerName: employees-module join
     * deferred (null, never fabricated). Timestamps render as ISO-8601
     * strings, matching the TS DTO wire shape.
     */
    /** Tenant-aware: names via foundation directory port (Wave AE). */
    PerformanceReviewDTO toDTOWithNames(PerformanceReview r) {
        return dtoMapper.toDTOWithNames(r);
    }

    /** Kept for callers in this package (e.g. the overview service); delegates to {@link PerformanceReviewDtoMapper}. */
    static PerformanceReviewDTO toDTO(PerformanceReview r) {
        return PerformanceReviewDtoMapper.toDTO(r);
    }
}
