package com.workzenhr.modules.lifecycle.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link OnboardingService} — port of TS
 * {@code services/onboarding.service.server.ts} + the OWNER gate in
 * {@code api/onboarding/route.ts}.
 *
 * <p><b>Shape decision (per wave brief):</b> {@link OnboardingContext} carries
 * no {@code employeeId} and {@link OnboardingChecklistDto} is the OWNER
 * tenant-setup checklist (profile/departments/employees/leaveTypes/
 * payrollRule/locations), NOT per-employee HrTask progress — so HrTask-based
 * counts cannot be surfaced through this contract and are not invented here.
 * (Per-employee checklist progress lives on the tasks/exits endpoints.)
 *
 * <p>What is computable from this module alone:
 * <ul>
 *   <li>OWNER gate: a present non-OWNER {@code actorRole} is rejected
 *       (403 FORBIDDEN, as in TS). A {@code null} role (header placeholder
 *       before the auth foundation lands) is not gated — documented.</li>
 *   <li>{@code profile} item: done iff tenant {@code industry} and
 *       {@code about} (supplied on the context) are both non-blank.</li>
 * </ul>
 *
 * <p>The remaining items need cross-module counts (departments, employees,
 * leave types, payroll rules, office locations, shifts, holidays, salary
 * structures). Those modules must not be imported, so without a wired
 * {@link OnboardingCountsReader} their {@code done} stays {@code null}
 * (unknown — never fabricated as true or false). {@code total} is the item
 * count; {@code done} counts items known to be done, so it is a lower bound.
 */
@Service
public class OnboardingServiceImpl implements OnboardingService {

    /**
     * Ordered by the first-run path (issue #107): org units → shifts/holidays
     * → leave types → import employees → salary structures, with the statutory
     * rule check last. Keys are stable and shared with the frontend ROUTES map.
     */
    private static final String[][] DEFERRED_ITEMS = {
        {"departments", "Create your first department",
            "Departments structure your org chart, reports and approvals."},
        {"locations", "Add an office location",
            "Locations power attendance and org profiles."},
        {"shiftsAndHolidays", "Set your shift and holiday calendar",
            "Attendance follows your default shift and holiday calendar."},
        {"leaveTypes", "Configure leave types",
            "Define leave policies such as Casual, Sick and Earned Leave."},
        {"employees", "Add your team members",
            "Import a CSV or add employees one by one."},
        {"salaryStructures", "Set up a salary structure",
            "Assign pay to an employee so payroll can produce their first payslip."},
        {"payrollRule", "Set up payroll rules",
            "Configure standard tax deductions and compliance contributions for your payroll runs."},
    };

    /** Optional cross-module setup counts: turns the five checklist items into real done flags. */
    private OnboardingCountsReader countsReader;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCountsReader(OnboardingCountsReader countsReader) {
        this.countsReader = countsReader;
    }

    @Override
    @Transactional(readOnly = true)
    public OnboardingChecklistDto getOnboardingChecklist(OnboardingContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        if (!"OWNER".equals(ctx.actorRole())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Only the workspace owner can view the onboarding checklist.");
        }

        List<OnboardingChecklistItemDto> items = new ArrayList<>();
        boolean profileDone = isNotBlank(ctx.industry()) && isNotBlank(ctx.about());
        items.add(new OnboardingChecklistItemDto(
                "profile",
                "Complete your organization profile",
                profileDone,
                "Add your industry and a short description under Settings > Organization."));
        OnboardingCountsReader.SetupCounts counts = setupCounts(ctx.tenantId());
        for (String[] deferred : DEFERRED_ITEMS) {
            // done is the real cross-module count > 0 when the count reader is
            // wired; null (unknown) only in wiring without the reader.
            Boolean done = counts == null ? null : isDone(deferred[0], counts);
            items.add(new OnboardingChecklistItemDto(deferred[0], deferred[1], done, deferred[2]));
        }

        int done = 0;
        for (OnboardingChecklistItemDto item : items) {
            if (Boolean.TRUE.equals(item.done())) {
                done++;
            }
        }
        return new OnboardingChecklistDto(items, done, items.size());
    }

    private OnboardingCountsReader.SetupCounts setupCounts(String tenantId) {
        if (countsReader == null) {
            return null;
        }
        try {
            return countsReader.counts(tenantId);
        } catch (RuntimeException ignored) {
            // Counts are enrichment: a failing read keeps done=null (unknown), never fabricated.
            return null;
        }
    }

    private static boolean isDone(String key, OnboardingCountsReader.SetupCounts counts) {
        return switch (key) {
            case "departments" -> counts.departments() > 0;
            case "employees" -> counts.employees() > 0;
            case "leaveTypes" -> counts.leaveTypes() > 0;
            case "payrollRule" -> counts.payrollRules() > 0;
            case "locations" -> counts.officeLocations() > 0;
            // A usable attendance calendar needs both a shift and holidays;
            // provisioning seeds both, so a fresh tenant starts ticked.
            case "shiftsAndHolidays" -> counts.shifts() > 0 && counts.holidays() > 0;
            case "salaryStructures" -> counts.salaryStructures() > 0;
            default -> false;
        };
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
