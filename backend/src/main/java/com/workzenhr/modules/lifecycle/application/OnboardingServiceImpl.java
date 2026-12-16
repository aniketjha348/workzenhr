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
 * <p>The remaining five items need cross-module counts (departments,
 * employees, leave types, payroll rules, office locations). Those modules
 * must not be imported, so their {@code done} stays {@code null} (unknown —
 * never fabricated as true or false) with the TS key/label/hint preserved.
 * {@code total} is the item count (6, as in TS); {@code done} counts items
 * known to be done, so it is a lower bound until the count contracts land.
 */
@Service
public class OnboardingServiceImpl implements OnboardingService {

    private static final String[][] DEFERRED_ITEMS = {
        {"departments", "Create your first department",
            "Departments structure your org chart, reports and approvals."},
        {"employees", "Add your team members",
            "Import a CSV or add employees one by one."},
        {"leaveTypes", "Configure leave types",
            "Define leave policies such as Casual, Sick and Earned Leave."},
        {"payrollRule", "Set up payroll rules",
            "Statutory configuration (PF, ESI, PT, TDS) used by payroll runs."},
        {"locations", "Add an office location",
            "Locations power attendance and org profiles."},
    };

    @Override
    @Transactional(readOnly = true)
    public OnboardingChecklistDto getOnboardingChecklist(OnboardingContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        if (ctx.actorRole() != null && !"OWNER".equals(ctx.actorRole())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "Only the workspace owner can view the onboarding checklist.");
        }

        List<OnboardingChecklistItemDto> items = new ArrayList<>();
        boolean profileDone = isNotBlank(ctx.industry()) && isNotBlank(ctx.about());
        items.add(new OnboardingChecklistItemDto(
                "profile",
                "Complete your organization profile",
                profileDone,
                "Add your industry and a short description under Settings -> Organization."));
        for (String[] deferred : DEFERRED_ITEMS) {
            // done=null (unknown): needs the owning module's count contract.
            items.add(new OnboardingChecklistItemDto(deferred[0], deferred[1], null, deferred[2]));
        }

        int done = 0;
        for (OnboardingChecklistItemDto item : items) {
            if (Boolean.TRUE.equals(item.done())) {
                done++;
            }
        }
        return new OnboardingChecklistDto(items, done, items.size());
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
