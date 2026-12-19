package com.workzenhr.modules.performance.application;

import com.workzenhr.modules.performance.domain.PipPlan;
import com.workzenhr.modules.performance.infrastructure.PipPlanRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Implementation of {@link PipService} (issue #113).
 *
 * <p>Access rules: HR ({@code performance:manage_cycles} / {@code :read_all})
 * sees every PIP; everyone else sees their own PIPs and PIPs they manage.
 * Creating a PIP needs HR, the employee themself, or their manager (checked
 * through the directory port's direct reports when available). Objectives,
 * check-ins and the end date are editable by the assigned manager or HR;
 * the outcome state is HR-only.
 */
@Service
@Transactional(readOnly = true)
public class PipServiceImpl implements PipService {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_INSTANT;
    private static final String OUTCOME_ACTIVE = "ACTIVE";
    private static final Set<String> OUTCOMES = Set.of("ACTIVE", "COMPLETED", "EXTENDED", "TERMINATED");

    private final PipPlanRepository pipRepository;
    private final EmployeeDirectoryPort directoryPort;

    public PipServiceImpl(PipPlanRepository pipRepository) {
        this(pipRepository, null);
    }

    @Autowired
    public PipServiceImpl(PipPlanRepository pipRepository, EmployeeDirectoryPort directoryPort) {
        this.pipRepository = pipRepository;
        this.directoryPort = directoryPort;
    }

    @Override
    public List<PipDTO> listPips(ReviewActorContext ctx) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        List<PipPlan> rows;
        if (PerformanceAccess.canManage(ctx) || PerformanceAccess.canReadAll(ctx)) {
            rows = nullToEmpty(pipRepository.findByTenantIdOrderByCreatedAtDesc(tenantId));
        } else if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            return List.of();
        } else {
            Map<String, PipPlan> merged = new LinkedHashMap<>();
            for (PipPlan row : nullToEmpty(pipRepository.findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(
                    tenantId, ctx.employeeId()))) {
                if (row != null) {
                    merged.put(row.getId(), row);
                }
            }
            for (PipPlan row : nullToEmpty(pipRepository.findByTenantIdAndManagerEmployeeIdOrderByCreatedAtDesc(
                    tenantId, ctx.employeeId()))) {
                if (row != null) {
                    merged.putIfAbsent(row.getId(), row);
                }
            }
            rows = new ArrayList<>(merged.values());
        }
        Map<String, String> names = names(tenantId, employeeIds(rows));
        List<PipDTO> out = new ArrayList<>();
        for (PipPlan row : rows) {
            if (row != null) {
                out.add(toDTO(row, names));
            }
        }
        return out;
    }

    @Override
    @Transactional
    public PipDTO createPip(ReviewActorContext ctx, PipCreateRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        if (body == null) {
            throw PerformanceAccess.validation("PIP details are required.");
        }
        String employeeId = PerformanceAccess.requireText(body.employeeId(), "Employee id is required.");
        String title = PerformanceAccess.requireText(body.title(), "PIP title is required.");
        if (title.length() < 3 || title.length() > 160) {
            throw PerformanceAccess.validation("PIP title must be between 3 and 160 characters.");
        }
        String startDate = requireDate(body.startDate(), "Start date");
        String endDate = requireDate(body.endDate(), "End date");
        if (endDate.compareTo(startDate) < 0) {
            throw PerformanceAccess.validation("End date must be on or after the start date.");
        }
        if (body.objectives() == null || body.objectives().isEmpty()) {
            throw PerformanceAccess.validation("At least one objective is required.");
        }
        for (PipObjectiveDTO objective : body.objectives()) {
            if (objective == null || PerformanceAccess.blankToNull(objective.title()) == null) {
                throw PerformanceAccess.validation("Every objective needs a title.");
            }
        }
        List<PipCheckinDTO> checkins = body.checkins() == null ? List.of() : body.checkins();
        for (PipCheckinDTO checkin : checkins) {
            if (checkin != null) {
                requireDate(checkin.date(), "Check-in date");
            }
        }

        boolean self = PerformanceAccess.isMe(ctx, employeeId);
        if (!self && !PerformanceAccess.canManage(ctx) && !isManagerOf(ctx, tenantId, employeeId)) {
            throw PerformanceAccess.forbidden("You can only create a PIP for yourself or your direct reports.");
        }

        PipPlan plan = new PipPlan();
        plan.setTenantId(tenantId);
        plan.setEmployeeId(employeeId);
        plan.setManagerEmployeeId(PerformanceAccess.blankToNull(body.managerEmployeeId()));
        plan.setTitle(title);
        plan.setReason(PerformanceAccess.blankToNull(body.reason()));
        plan.setObjectivesJson(PerformanceJson.write(normalizeObjectives(body.objectives())));
        plan.setCheckinsJson(PerformanceJson.write(normalizeCheckins(checkins)));
        plan.setStartDate(startDate);
        plan.setEndDate(endDate);
        plan.setOutcome(OUTCOME_ACTIVE);
        plan.setCreatedByEmail(ctx == null ? null : ctx.actorEmail());
        return toDTO(pipRepository.save(plan), names(tenantId, List.of(employeeId,
                plan.getManagerEmployeeId() == null ? employeeId : plan.getManagerEmployeeId())));
    }

    @Override
    @Transactional
    public PipDTO patchPip(ReviewActorContext ctx, String id, PipPatchRequestDTO body) {
        String tenantId = PerformanceAccess.requireTenant(ctx);
        PipPlan plan = findPlan(id, tenantId);
        if (body == null) {
            throw PerformanceAccess.validation("PIP details are required.");
        }
        boolean manage = PerformanceAccess.canManage(ctx);
        boolean managerOfRecord = PerformanceAccess.isMe(ctx, plan.getManagerEmployeeId());
        if (!manage && !managerOfRecord) {
            throw PerformanceAccess.forbidden("Only the assigned manager or HR can update this PIP.");
        }
        if (body.outcome() != null && !manage) {
            throw PerformanceAccess.forbidden("Only HR can set the PIP outcome.");
        }
        boolean changed = false;
        if (body.objectives() != null) {
            plan.setObjectivesJson(PerformanceJson.write(normalizeObjectives(body.objectives())));
            changed = true;
        }
        if (body.checkins() != null) {
            for (PipCheckinDTO checkin : body.checkins()) {
                if (checkin != null) {
                    requireDate(checkin.date(), "Check-in date");
                }
            }
            plan.setCheckinsJson(PerformanceJson.write(normalizeCheckins(body.checkins())));
            changed = true;
        }
        if (body.endDate() != null) {
            String endDate = requireDate(body.endDate(), "End date");
            if (endDate.compareTo(plan.getStartDate()) < 0) {
                throw PerformanceAccess.validation("End date must be on or after the start date.");
            }
            plan.setEndDate(endDate);
            changed = true;
        }
        if (body.outcome() != null) {
            if (!OUTCOMES.contains(body.outcome())) {
                throw PerformanceAccess.validation("Unknown PIP outcome: " + body.outcome());
            }
            plan.setOutcome(body.outcome());
            changed = true;
        }
        if (body.outcomeNote() != null) {
            plan.setOutcomeNote(PerformanceAccess.blankToNull(body.outcomeNote()));
            changed = true;
        }
        if (!changed) {
            throw new com.workzenhr.common.BusinessException("NO_CHANGES", 400, "Nothing to update.");
        }
        return toDTO(pipRepository.save(plan), names(tenantId, List.of(plan.getEmployeeId(),
                plan.getManagerEmployeeId() == null ? plan.getEmployeeId() : plan.getManagerEmployeeId())));
    }

    // ------------------------------------------------------------------

    private PipPlan findPlan(String id, String tenantId) {
        if (id == null || id.isBlank()) {
            throw PerformanceAccess.notFound("PIP not found.");
        }
        Optional<PipPlan> found = pipRepository.findByIdAndTenantId(id, tenantId);
        if (found == null || found.isEmpty()) {
            throw PerformanceAccess.notFound("PIP not found.");
        }
        return found.get();
    }

    private boolean isManagerOf(ReviewActorContext ctx, String tenantId, String employeeId) {
        if (directoryPort == null || ctx == null || ctx.employeeId() == null) {
            return false;
        }
        try {
            List<String> reports = directoryPort.directReportIds(tenantId, ctx.employeeId());
            return reports != null && reports.contains(employeeId);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static List<PipObjectiveDTO> normalizeObjectives(List<PipObjectiveDTO> raw) {
        List<PipObjectiveDTO> out = new ArrayList<>();
        for (PipObjectiveDTO objective : raw) {
            if (objective == null) {
                continue;
            }
            String status = objective.status() == null ? "OPEN" : objective.status();
            if (!Set.of("OPEN", "MET", "NOT_MET").contains(status)) {
                throw PerformanceAccess.validation("Objective status must be OPEN, MET or NOT_MET.");
            }
            out.add(new PipObjectiveDTO(objective.title().trim(),
                    PerformanceAccess.blankToNull(objective.target()), status));
        }
        return out;
    }

    private static List<PipCheckinDTO> normalizeCheckins(List<PipCheckinDTO> raw) {
        List<PipCheckinDTO> out = new ArrayList<>();
        for (PipCheckinDTO checkin : raw) {
            if (checkin == null) {
                continue;
            }
            String status = checkin.status() == null ? "PENDING" : checkin.status();
            if (!Set.of("PENDING", "DONE", "MISSED").contains(status)) {
                throw PerformanceAccess.validation("Check-in status must be PENDING, DONE or MISSED.");
            }
            out.add(new PipCheckinDTO(checkin.date(), PerformanceAccess.blankToNull(checkin.note()), status));
        }
        return out;
    }

    private Map<String, String> names(String tenantId, List<String> ids) {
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

    private static List<String> employeeIds(List<PipPlan> rows) {
        Set<String> ids = new java.util.LinkedHashSet<>();
        for (PipPlan row : rows) {
            if (row != null) {
                if (row.getEmployeeId() != null) {
                    ids.add(row.getEmployeeId());
                }
                if (row.getManagerEmployeeId() != null) {
                    ids.add(row.getManagerEmployeeId());
                }
            }
        }
        return new ArrayList<>(ids);
    }

    private static PipDTO toDTO(PipPlan plan, Map<String, String> names) {
        return new PipDTO(
                plan.getId(),
                plan.getEmployeeId(),
                names.get(plan.getEmployeeId()),
                plan.getManagerEmployeeId(),
                names.get(plan.getManagerEmployeeId()),
                plan.getTitle(),
                plan.getReason(),
                PerformanceJson.readList(plan.getObjectivesJson(), PipObjectiveDTO.class),
                plan.getStartDate(),
                plan.getEndDate(),
                PerformanceJson.readList(plan.getCheckinsJson(), PipCheckinDTO.class),
                plan.getOutcome(),
                plan.getOutcomeNote(),
                plan.getCreatedByEmail(),
                plan.getCreatedAt() == null ? null : ISO.format(plan.getCreatedAt()));
    }

    private static String requireDate(String value, String label) {
        String date = PerformanceAccess.requireText(value, label + " is required.");
        if (!date.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            throw PerformanceAccess.validation(label + " must be YYYY-MM-DD.");
        }
        return date;
    }

    private static <T> List<T> nullToEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
