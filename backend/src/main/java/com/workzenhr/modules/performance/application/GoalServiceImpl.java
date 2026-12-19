package com.workzenhr.modules.performance.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.performance.domain.Goal;
import com.workzenhr.modules.performance.infrastructure.GoalRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Implementation of {@link GoalService} — port of TS
 * {@code services/goal.service.server.ts} ({@code listGoals}/{@code createGoal}/
 * {@code patchGoal}).
 *
 * <p>Mirrored TS rules:
 * <ul>
 *   <li>List: {@code scope=all} needs {@code performance:read_all};
 *       {@code scope=mine} is scoped to the caller's employee profile (no
 *       profile → empty page, no query), optional {@code quarter} filter,
 *       rows ordered {@code createdAt} descending.</li>
 *   <li>Create: an explicit {@code employeeId} other than the caller's own
 *       needs {@code performance:read_all} or {@code performance:manage_cycles};
 *       without one the caller's profile is required
 *       ({@code NO_EMPLOYEE_PROFILE}). Progress is always derived:
 *       {@code clamp(round(current/target*100), 0, 100)}; {@code currentValue}
 *       defaults to 0 and {@code targetValue} must be positive. Status is
 *       {@code COMPLETED} at 100%, otherwise {@code ON_TRACK}. There is no
 *       period date pair on goals (the {@code periodEnd >= periodStart} refine
 *       belongs to review creation); {@code quarter}/{@code dueDate} formats
 *       are re-validated here.</li>
 *   <li>Patch: find-by-id is tenant-scoped (404 before 403); owner or
 *       {@code read_all}/{@code manage_cycles} may update. {@code currentValue}
 *       recomputes progress ({@code status follows progress}: reaching 100%
 *       always completes — even over an explicit status in the same patch —
 *       and dropping below 100% reopens a {@code COMPLETED} goal to
 *       {@code ON_TRACK} unless a status is set in the same patch); an explicit
 *       {@code status} otherwise applies as-is. An empty patch is
 *       {@code NO_CHANGES}. {@code COMPLETED} is not a guarded terminal state
 *       in TS — reopen-on-drop is the only rule.</li>
 * </ul>
 *
 * <p>Error codes: NOT_FOUND (404, TS {@code GOAL_NOT_FOUND}) and FORBIDDEN
 * (403) use {@link ErrorCodes}; the remaining TS codes are preserved verbatim
 * ({@code NO_EMPLOYEE_PROFILE} 400, {@code NO_CHANGES} 400).
 *
 * <p>Deferred (cross-module, documented — not faked): {@code employeeName}
 * enrichment (employees-module join — the DTO field stays null, never
 * fabricated) and employee-existence validation on create (employees
 * contract not available to this module; ownership rules above still apply),
 * tenant audit writes ({@code performance.goal_created/goal_updated}), and
 * the TS route-level feature/maintenance gates (HTTP layer). There is no
 * TS get-by-id goal operation; the tenant-scoped find inside patch is the
 * only single-goal read (404 {@code "Goal not found."}).
 */
@Service
@Transactional(readOnly = true)
public class GoalServiceImpl implements GoalService {

    private static final String PERM_READ_ALL = "performance:read_all";
    private static final String PERM_MANAGE_CYCLES = "performance:manage_cycles";

    private static final String STATUS_ON_TRACK = "ON_TRACK";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final Set<String> STATUSES = Set.of("ON_TRACK", "AT_RISK", "BEHIND", "COMPLETED");

    private final GoalRepository goalRepository;
    private final EmployeeDirectoryPort directoryPort;

    public GoalServiceImpl(GoalRepository goalRepository) {
        this(goalRepository, null);
    }

    @Autowired
    public GoalServiceImpl(GoalRepository goalRepository, EmployeeDirectoryPort directoryPort) {
        this.goalRepository = goalRepository;
        this.directoryPort = directoryPort;
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Override
    public GoalListResponseDTO listGoals(GoalActorContext ctx, GoalListQueryDTO query) {
        String tenantId = requireTenant(ctx);
        String scope = normalizeScope(query == null ? null : query.scope());
        int page = normalizePage(query == null ? 0 : query.page());
        int pageSize = normalizePageSize(query == null ? 0 : query.pageSize());
        String quarter = blankToNull(query == null ? null : query.quarter());

        if ("all".equals(scope)) {
            if (!hasPermission(ctx, PERM_READ_ALL)) {
                throw forbidden("You do not have permission to view all goals.");
            }
        } else if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            // Mine without an employee profile: TS returns an empty page.
            return new GoalListResponseDTO(List.of(), 0, page, pageSize);
        }

        PageRequest pageable = PageRequest.of(page - 1, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Goal> result;
        if ("all".equals(scope)) {
            result = quarter != null
                    ? goalRepository.findByTenantIdAndQuarter(tenantId, quarter, pageable)
                    : goalRepository.findByTenantId(tenantId, pageable);
        } else {
            result = quarter != null
                    ? goalRepository.findByTenantIdAndEmployeeIdAndQuarter(tenantId, ctx.employeeId(), quarter, pageable)
                    : goalRepository.findByTenantIdAndEmployeeId(tenantId, ctx.employeeId(), pageable);
        }
        if (result == null) {
            result = new PageImpl<>(List.of(), pageable, 0);
        }

        List<GoalDTO> rows = new ArrayList<>();
        if (result.getContent() != null) {
            for (Goal goal : result.getContent()) {
                if (goal != null) {
                    rows.add(toDTOWithNames(goal));
                }
            }
        }
        return new GoalListResponseDTO(rows, result.getTotalElements(), page, pageSize);
    }

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public GoalDTO createGoal(GoalActorContext ctx, GoalCreateRequestDTO body) {
        String tenantId = requireTenant(ctx);
        if (body == null) {
            throw validation("Goal details are required.");
        }
        String title = body.title() == null ? "" : body.title().trim();
        if (title.length() < 3 || title.length() > 160) {
            throw validation("Title must be between 3 and 160 characters.");
        }
        String metric = body.metric() == null ? "" : body.metric().trim();
        if (metric.isEmpty() || metric.length() > 80) {
            throw validation("Metric must be between 1 and 80 characters.");
        }
        String description = blankToNull(body.description());
        if (body.description() != null && body.description().trim().length() > 2000) {
            throw validation("Description must be at most 2000 characters.");
        }
        String unit = blankToNull(body.unit());
        if (body.unit() != null && body.unit().trim().length() > 20) {
            throw validation("Unit must be at most 20 characters.");
        }
        if (body.targetValue() == null || body.targetValue() <= 0) {
            throw validation("Target value must be greater than zero.");
        }
        double currentValue = body.currentValue() == null ? 0d : body.currentValue();
        if (currentValue < 0) {
            throw validation("Current value must be at least 0.");
        }
        String quarter = body.quarter() == null ? "" : body.quarter().trim();
        if (!quarter.matches("^Q[1-4] \\d{4}$")) {
            throw validation("quarter must look like 'Q1 2026'");
        }
        String dueDate = blankToNull(body.dueDate());
        if (dueDate != null && !dueDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            throw validation("dueDate must be YYYY-MM-DD");
        }
        String parentGoalId = blankToNull(body.parentGoalId());
        validateAlignment(tenantId, parentGoalId, quarter, null);
        int weight = body.weight() == null ? 100 : body.weight();
        if (weight < 1 || weight > 100) {
            throw validation("Weight must be between 1 and 100.");
        }
        String alignmentLevel = normalizeAlignmentLevel(body.alignmentLevel(),
                parentGoalId == null ? "INDIVIDUAL" : derivedAlignmentLevel(tenantId, parentGoalId));

        String employeeId;
        String requestedEmployeeId = blankToNull(body.employeeId());
        if (requestedEmployeeId != null) {
            boolean isSelf = requestedEmployeeId.equals(ctx.employeeId());
            if (!isSelf && !hasPermission(ctx, PERM_READ_ALL) && !hasPermission(ctx, PERM_MANAGE_CYCLES)) {
                throw forbidden("You can only create goals for yourself.");
            }
            // Re-validate the supplied employee id through the tenant-scoped
            // directory (deleted, stale and cross-tenant ids are rejected).
            employeeId = requireLiveEmployee(tenantId, requestedEmployeeId);
        } else {
            if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
                throw new BusinessException("NO_EMPLOYEE_PROFILE", 400,
                        "Your account is not linked to an employee profile.");
            }
            employeeId = requireLiveEmployee(tenantId, ctx.employeeId());
        }

        int progress = computeProgress(currentValue, body.targetValue());

        Goal goal = new Goal();
        goal.setTenantId(tenantId);
        goal.setEmployeeId(employeeId);
        goal.setTitle(title);
        goal.setDescription(description);
        goal.setMetric(metric);
        goal.setTargetValue(body.targetValue());
        goal.setCurrentValue(currentValue);
        goal.setUnit(unit);
        goal.setProgress(progress);
        goal.setStatus(progress >= 100 ? STATUS_COMPLETED : STATUS_ON_TRACK);
        goal.setQuarter(quarter);
        goal.setDueDate(dueDate);
        goal.setParentGoalId(parentGoalId);
        goal.setWeight(weight);
        goal.setAlignmentLevel(alignmentLevel);

        Goal saved = goalRepository.save(goal);
        return toDTOWithNames(saved != null ? saved : goal);
    }

    // ------------------------------------------------------------------
    // Patch
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public GoalDTO patchGoal(GoalActorContext ctx, String id, GoalPatchRequestDTO body) {
        String tenantId = requireTenant(ctx);
        Goal goal = findGoal(id, tenantId);
        if (body == null) {
            throw new BusinessException("NO_CHANGES", 400, "Nothing to update.");
        }
        if (body.currentValue() != null && body.currentValue() < 0) {
            throw validation("Current value must be at least 0.");
        }
        String requestedStatus = blankToNull(body.status());
        if (requestedStatus != null && !STATUSES.contains(requestedStatus)) {
            throw validation("Unknown goal status: " + requestedStatus);
        }

        boolean isOwner = ctx.employeeId() != null && ctx.employeeId().equals(goal.getEmployeeId());
        if (!isOwner && !hasPermission(ctx, PERM_READ_ALL) && !hasPermission(ctx, PERM_MANAGE_CYCLES)) {
            throw forbidden("You can only update your own goals.");
        }

        boolean hasCurrentValue = body.currentValue() != null;
        boolean hasAlignment = body.parentGoalId() != null || body.weight() != null
                || body.alignmentLevel() != null;
        if (!hasCurrentValue && requestedStatus == null && !hasAlignment) {
            // TS: an empty data object is NO_CHANGES.
            throw new BusinessException("NO_CHANGES", 400, "Nothing to update.");
        }

        Integer newProgress = goal.getProgress();
        if (hasCurrentValue) {
            newProgress = computeProgress(body.currentValue(), goal.getTargetValue());
        }
        // Status follows progress when currentValue moves (TS order):
        // >=100% always completes; else an explicit status wins; else a
        // drop below 100% reopens a COMPLETED goal.
        String newStatus = goal.getStatus();
        if (hasCurrentValue && newProgress != null && newProgress >= 100) {
            newStatus = STATUS_COMPLETED;
        } else if (requestedStatus != null) {
            newStatus = requestedStatus;
        } else if (hasCurrentValue && STATUS_COMPLETED.equals(goal.getStatus())) {
            newStatus = STATUS_ON_TRACK;
        }

        if (hasCurrentValue) {
            goal.setCurrentValue(body.currentValue());
            goal.setProgress(newProgress);
        }
        goal.setStatus(newStatus);
        if (body.parentGoalId() != null) {
            String parentGoalId = blankToNull(body.parentGoalId());
            validateAlignment(tenantId, parentGoalId, goal.getQuarter(), goal.getId());
            goal.setParentGoalId(parentGoalId);
        }
        if (body.weight() != null) {
            if (body.weight() < 1 || body.weight() > 100) {
                throw validation("Weight must be between 1 and 100.");
            }
            goal.setWeight(body.weight());
        }
        if (body.alignmentLevel() != null) {
            goal.setAlignmentLevel(normalizeAlignmentLevel(body.alignmentLevel(), goal.getAlignmentLevel()));
        }

        Goal saved = goalRepository.save(goal);
        return toDTOWithNames(saved != null ? saved : goal);
    }

    // ------------------------------------------------------------------
    // Alignment tree (issue #113)
    // ------------------------------------------------------------------

    @Override
    public List<GoalNodeDTO> goalTree(GoalActorContext ctx, String quarter) {
        String tenantId = requireTenant(ctx);
        String q = blankToNull(quarter);
        if (q != null && !q.matches("^Q[1-4] \\d{4}$")) {
            throw validation("quarter must look like 'Q1 2026'");
        }
        List<Goal> goals;
        if (hasPermission(ctx, PERM_READ_ALL) || hasPermission(ctx, PERM_MANAGE_CYCLES)) {
            goals = q != null ? goalRepository.findByTenantIdAndQuarter(tenantId, q)
                    : goalRepository.findByTenantId(tenantId);
        } else {
            if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
                return List.of();
            }
            goals = q != null
                    ? goalRepository.findByTenantIdAndEmployeeIdAndQuarter(tenantId, ctx.employeeId(), q)
                    : goalRepository.findByTenantIdAndEmployeeId(tenantId, ctx.employeeId());
        }
        if (goals == null) {
            goals = List.of();
        }
        java.util.Map<String, Goal> byId = new java.util.LinkedHashMap<>();
        for (Goal goal : goals) {
            if (goal != null && goal.getId() != null) {
                byId.put(goal.getId(), goal);
            }
        }
        java.util.Map<String, List<Goal>> childrenByParent = new java.util.HashMap<>();
        List<Goal> roots = new ArrayList<>();
        for (Goal goal : byId.values()) {
            String parentId = goal.getParentGoalId();
            if (parentId != null && byId.containsKey(parentId)) {
                childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(goal);
            } else {
                roots.add(goal);
            }
        }
        java.util.Comparator<Goal> order = java.util.Comparator
                .comparingInt((Goal g) -> alignmentRank(g.getAlignmentLevel()))
                .thenComparing(g -> g.getTitle() == null ? "" : g.getTitle())
                .thenComparing(Goal::getId);
        roots.sort(order);
        childrenByParent.values().forEach(children -> children.sort(order));
        java.util.Map<String, String> names = new java.util.HashMap<>();
        if (directoryPort != null) {
            java.util.List<String> employeeIds = byId.values().stream()
                    .map(Goal::getEmployeeId).filter(java.util.Objects::nonNull).distinct().toList();
            if (!employeeIds.isEmpty()) {
                var summaries = directoryPort.summariesById(tenantId, employeeIds);
                if (summaries != null) {
                    summaries.forEach((id, summary) -> {
                        if (summary != null && summary.displayName() != null) {
                            names.put(id, summary.displayName());
                        }
                    });
                }
            }
        }
        List<GoalNodeDTO> out = new ArrayList<>();
        for (Goal root : roots) {
            out.add(toNode(root, childrenByParent, names, new java.util.HashSet<>(), 0));
        }
        return out;
    }

    private GoalNodeDTO toNode(Goal goal, java.util.Map<String, List<Goal>> childrenByParent,
                               java.util.Map<String, String> names, java.util.Set<String> visited, int depth) {
        List<GoalNodeDTO> children = new ArrayList<>();
        // Guard against legacy cycles: a repeated id or a 20-level depth cap
        // simply stops the recursion instead of overflowing the stack.
        if (depth < 20 && visited.add(goal.getId())) {
            for (Goal child : childrenByParent.getOrDefault(goal.getId(), List.of())) {
                children.add(toNode(child, childrenByParent, names, visited, depth + 1));
            }
        }
        return new GoalNodeDTO(toDTO(goal, names.get(goal.getEmployeeId())), children);
    }

    private static int alignmentRank(String level) {
        if ("COMPANY".equals(level)) {
            return 0;
        }
        if ("DEPARTMENT".equals(level)) {
            return 1;
        }
        return 2;
    }

    private static String normalizeAlignmentLevel(String level, String fallback) {
        String normalized = level == null ? fallback : level.trim().toUpperCase();
        if (normalized == null || normalized.isBlank()) {
            normalized = "INDIVIDUAL";
        }
        if (!Set.of("COMPANY", "DEPARTMENT", "INDIVIDUAL").contains(normalized)) {
            throw validation("alignmentLevel must be COMPANY, DEPARTMENT or INDIVIDUAL.");
        }
        return normalized;
    }

    private String derivedAlignmentLevel(String tenantId, String parentGoalId) {
        Optional<Goal> parent = goalRepository.findByIdAndTenantId(parentGoalId, tenantId);
        String parentLevel = parent == null || parent.isEmpty() ? null : parent.get().getAlignmentLevel();
        if ("COMPANY".equals(parentLevel)) {
            return "DEPARTMENT";
        }
        return "INDIVIDUAL";
    }

    /**
     * Parent must exist in the tenant, sit in the same quarter and never form
     * a cycle (walk up from the proposed parent; depth-capped).
     */
    private void validateAlignment(String tenantId, String parentGoalId, String quarter, String selfId) {
        if (parentGoalId == null) {
            return;
        }
        if (parentGoalId.equals(selfId)) {
            throw validation("A goal cannot be its own parent.");
        }
        Optional<Goal> parent = goalRepository.findByIdAndTenantId(parentGoalId, tenantId);
        if (parent == null || parent.isEmpty()) {
            throw validation("Parent goal not found.");
        }
        if (quarter != null && !quarter.equals(parent.get().getQuarter())) {
            throw validation("Parent goal must be in the same quarter.");
        }
        String cursor = parentGoalId;
        int depth = 0;
        while (cursor != null && depth++ < 50) {
            Optional<Goal> current = goalRepository.findByIdAndTenantId(cursor, tenantId);
            if (current == null || current.isEmpty()) {
                break;
            }
            String next = current.get().getParentGoalId();
            if (selfId != null && selfId.equals(next)) {
                throw validation("That parent would create a goal alignment cycle.");
            }
            cursor = next;
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Supplied employee ids must resolve to a live employee of the tenant.
     * Skipped when no directory port is wired (null in legacy unit tests).
     */
    private String requireLiveEmployee(String tenantId, String employeeId) {
        if (directoryPort != null && !directoryPort.isLiveEmployee(tenantId, employeeId)) {
            throw new BusinessException("EMPLOYEE_NOT_FOUND", 404, "Employee not found.");
        }
        return employeeId;
    }

    private Goal findGoal(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Goal not found.");
        }
        Optional<Goal> found = goalRepository.findByIdAndTenantId(id, tenantId);
        if (found == null || found.isEmpty()) {
            throw new BusinessException(ErrorCodes.NOT_FOUND, 404, "Goal not found.");
        }
        return found.get();
    }

    /** TS: {@code clamp(Math.round(current/target*100), 0, 100)}. */
    static int computeProgress(double currentValue, Double targetValue) {
        if (targetValue == null || targetValue <= 0) {
            return 0;
        }
        long rounded = Math.round((currentValue / targetValue) * 100d);
        if (rounded < 0) {
            return 0;
        }
        if (rounded > 100) {
            return 100;
        }
        return (int) rounded;
    }

    private static String requireTenant(GoalActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw validation("Tenant context is required.");
        }
        return ctx.tenantId();
    }

    private static boolean hasPermission(GoalActorContext ctx, String permission) {
        // TS hasPerm: a "*" grant satisfies every permission.
        return ctx != null && ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }

    private static String normalizeScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return "mine";
        }
        String normalized = scope.trim();
        if (!"mine".equals(normalized) && !"all".equals(normalized)) {
            throw validation("Unknown goal scope: " + scope);
        }
        return normalized;
    }

    private static int normalizePage(int page) {
        return page < 1 ? 1 : page;
    }

    private static int normalizePageSize(int pageSize) {
        if (pageSize < 1) {
            return 50;
        }
        return Math.min(pageSize, 100);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BusinessException forbidden(String message) {
        return new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
    }

    private static BusinessException validation(String message) {
        return new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, message);
    }

    /** Tenant-aware: employeeName via foundation directory port (Wave AE). */
    GoalDTO toDTOWithNames(Goal g) {
        String name = null;
        if (directoryPort != null && g != null && g.getTenantId() != null && g.getEmployeeId() != null) {
            var s = directoryPort.summariesById(g.getTenantId(), java.util.List.of(g.getEmployeeId())).get(g.getEmployeeId());
            name = s == null ? null : s.displayName();
        }
        return toDTO(g, name);
    }

    static GoalDTO toDTO(Goal g, String employeeName) {
        return new GoalDTO(
                g.getId(),
                g.getEmployeeId(),
                employeeName,
                g.getTitle(),
                g.getDescription(),
                g.getMetric(),
                g.getTargetValue(),
                g.getCurrentValue(),
                g.getUnit(),
                g.getProgress(),
                g.getStatus(),
                g.getQuarter(),
                g.getDueDate(),
                g.getParentGoalId(),
                g.getWeight(),
                g.getAlignmentLevel());
    }



    /** Legacy static (tests/overview): employeeName null. */
    static GoalDTO toDTO(Goal g) { return toDTO(g, (String) null); }

}
