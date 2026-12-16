package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.performance.domain.Goal;
import com.workzenhr.modules.performance.domain.PerformanceReview;
import com.workzenhr.modules.performance.infrastructure.GoalRepository;
import com.workzenhr.modules.performance.infrastructure.PerformanceReviewRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementation of {@link PerformanceOverviewService} — port of TS
 * {@code services/overview.service.server.ts} ({@code getPerformanceOverview}).
 *
 * <p>Mirrored TS rules: cycle rollups (reviews grouped by cycle with
 * total / SUBMITTED / ACKNOWLEDGED counts from this module's own review
 * repository) are visible only to {@code performance:read_all} /
 * {@code performance:manage_cycles} holders — everyone else gets an empty
 * cycle list while privileged callers' facts are never queried for them.
 * Everyone with an employee profile gets their own goals (newest first)
 * and their own SUBMITTED/ACKNOWLEDGED reviews (newest first); without a
 * profile both lists are empty. Cycles sort by their latest review
 * {@code createdAt} descending. The existing DTO carries no goal-by-status
 * counts, so none are invented — goals are returned as the caller's list,
 * exactly as TS.
 *
 * <p>Deferred (cross-module, documented — not faked):
 * {@code employeeName}/{@code employeeCode}/{@code reviewerName}
 * enrichment (employees-module join — DTO fields stay null via the shared
 * mappers), and the TS route-level feature gate (HTTP layer).
 */
@Service
@Transactional(readOnly = true)
public class PerformanceOverviewServiceImpl implements PerformanceOverviewService {

    private static final String PERM_READ_ALL = "performance:read_all";
    private static final String PERM_MANAGE_CYCLES = "performance:manage_cycles";

    private static final String STATUS_SUBMITTED = "SUBMITTED";
    private static final String STATUS_ACKNOWLEDGED = "ACKNOWLEDGED";
    private static final List<String> VISIBLE_TO_EMPLOYEE = List.of(STATUS_SUBMITTED, STATUS_ACKNOWLEDGED);

    private final GoalRepository goalRepository;
    private final PerformanceReviewRepository reviewRepository;

    private final com.workzenhr.platform.tenant.EmployeeDirectoryPort directoryPort;

    public PerformanceOverviewServiceImpl(GoalRepository goalRepository,
                                          PerformanceReviewRepository reviewRepository) {
        this(goalRepository, reviewRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PerformanceOverviewServiceImpl(GoalRepository goalRepository,
                                          PerformanceReviewRepository reviewRepository,
                                          com.workzenhr.platform.tenant.EmployeeDirectoryPort directoryPort) {
        this.goalRepository = goalRepository;
        this.reviewRepository = reviewRepository;
        this.directoryPort = directoryPort;
    }

    @Override
    public PerformanceOverviewDTO getPerformanceOverview(OverviewActorContext ctx) {
        String tenantId = requireTenant(ctx);
        boolean canSeeCycles = hasPermission(ctx, PERM_READ_ALL) || hasPermission(ctx, PERM_MANAGE_CYCLES);
        String employeeId = ctx.employeeId();
        boolean hasEmployeeProfile = employeeId != null && !employeeId.isBlank();

        // Cycle-wide rollups are visible only to privileged roles; everyone
        // else still gets their own goals and submitted reviews (TS).
        List<PerformanceReview> allReviews = canSeeCycles
                ? nullToEmpty(reviewRepository.findAllByTenantId(tenantId))
                : List.of();
        List<Goal> myGoals = hasEmployeeProfile
                ? nullToEmpty(goalRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(tenantId, employeeId))
                : List.of();
        List<PerformanceReview> myReviews = hasEmployeeProfile
                ? nullToEmpty(reviewRepository
                        .findByTenantIdAndEmployeeIdAndStatusInOrderByCreatedAtDesc(
                                tenantId, employeeId, VISIBLE_TO_EMPLOYEE))
                : List.of();

        // Cycle rollups (most recently created review first) — aggregation
        // mirrors the TS Map fold exactly.
        Map<String, CycleAgg> cycleAgg = new LinkedHashMap<>();
        for (PerformanceReview r : allReviews) {
            if (r == null) {
                continue;
            }
            CycleAgg agg = cycleAgg.computeIfAbsent(r.getCycleName(), name -> new CycleAgg());
            agg.total += 1;
            if (STATUS_SUBMITTED.equals(r.getStatus())) {
                agg.submitted += 1;
            }
            if (STATUS_ACKNOWLEDGED.equals(r.getStatus())) {
                agg.acknowledged += 1;
            }
            Instant createdAt = r.getCreatedAt();
            if (createdAt != null && (agg.lastCreatedAt == null || createdAt.isAfter(agg.lastCreatedAt))) {
                agg.lastCreatedAt = createdAt;
            }
        }
        List<Map.Entry<String, CycleAgg>> sortedCycles = new ArrayList<>(cycleAgg.entrySet());
        // Most-recently-created cycle first; a missing createdAt sorts last.
        sortedCycles.sort((a, b) -> {
            Instant aLast = a.getValue().lastCreatedAt;
            Instant bLast = b.getValue().lastCreatedAt;
            if (aLast == bLast) {
                return 0;
            }
            if (aLast == null) {
                return 1;
            }
            if (bLast == null) {
                return -1;
            }
            return bLast.compareTo(aLast);
        });
        List<PerformanceCycleSummaryDTO> cycles = sortedCycles.stream()
                .map(entry -> new PerformanceCycleSummaryDTO(
                        entry.getKey(), entry.getValue().total, entry.getValue().submitted,
                        entry.getValue().acknowledged))
                .toList();

        List<GoalDTO> myGoalDtos = new ArrayList<>();
        for (Goal goal : myGoals) {
            if (goal != null) {
                myGoalDtos.add(goalWithNames(goal));
            }
        }
        List<PerformanceReviewDTO> myReviewDtos = new ArrayList<>();
        for (PerformanceReview review : myReviews) {
            if (review != null) {
                myReviewDtos.add(reviewWithNames(review));
            }
        }

        return new PerformanceOverviewDTO(cycles, myGoalDtos, myReviewDtos);
    }

    private GoalDTO goalWithNames(Goal goal) {
        if (directoryPort == null || goal.getTenantId() == null || goal.getEmployeeId() == null) {
            return GoalServiceImpl.toDTO(goal);
        }
        var s = directoryPort.summariesById(goal.getTenantId(), java.util.List.of(goal.getEmployeeId())).get(goal.getEmployeeId());
        return GoalServiceImpl.toDTO(goal, s == null ? null : s.displayName());
    }

    private PerformanceReviewDTO reviewWithNames(PerformanceReview review) {
        PerformanceReviewDTO base = PerformanceReviewServiceImpl.toDTO(review);
        if (directoryPort == null || review.getTenantId() == null) {
            return base;
        }
        java.util.List<String> ids = new java.util.ArrayList<>();
        if (review.getEmployeeId() != null) ids.add(review.getEmployeeId());
        if (review.getReviewerId() != null && !review.getReviewerId().equals(review.getEmployeeId())) ids.add(review.getReviewerId());
        var map = directoryPort.summariesById(review.getTenantId(), ids);
        var emp = review.getEmployeeId() == null ? null : map.get(review.getEmployeeId());
        var rev = review.getReviewerId() == null ? null : map.get(review.getReviewerId());
        return new PerformanceReviewDTO(base.id(), base.employeeId(),
                emp == null ? null : emp.displayName(), emp == null ? null : emp.employeeCode(),
                base.reviewerId(), rev == null ? null : rev.displayName(), base.cycleName(),
                base.periodStart(), base.periodEnd(), base.status(), base.dueDate(), base.ratings(),
                base.overallRating(), base.strengths(), base.improvements(), base.employeeComment(),
                base.submittedAt(), base.acknowledgedAt());
    }

    private static final class CycleAgg {
        long total;
        long submitted;
        long acknowledged;
        Instant lastCreatedAt;
    }

    private static <T> List<T> nullToEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static String requireTenant(OverviewActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return ctx.tenantId();
    }

    private static boolean hasPermission(OverviewActorContext ctx, String permission) {
        // TS hasPerm: a "*" grant satisfies every permission.
        return ctx != null && ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }
}
