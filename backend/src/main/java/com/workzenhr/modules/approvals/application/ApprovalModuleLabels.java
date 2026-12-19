package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalModule;
import java.util.Map;

/**
 * Human labels for approval modules, shared by the workflow builder, the
 * delegation panel and the inbox banners so a module is named the same way
 * everywhere. Unknown/absent modules fall back to their raw name.
 */
public final class ApprovalModuleLabels {

    private static final Map<ApprovalModule, String> LABELS = Map.of(
            ApprovalModule.LEAVE, "Leave",
            ApprovalModule.WFH, "Work from home",
            ApprovalModule.ATTENDANCE_CORRECTION, "Attendance correction",
            ApprovalModule.EXPENSE, "Expense",
            ApprovalModule.LETTER, "Letter",
            ApprovalModule.EXIT, "Exit",
            ApprovalModule.EMPLOYEE_PROFILE, "Employee profile change");

    private ApprovalModuleLabels() {
    }

    public static String of(ApprovalModule module) {
        if (module == null) {
            return null;
        }
        return LABELS.getOrDefault(module, module.name());
    }

    /** Label for a stored module name; null/blank means "all modules". */
    public static String ofName(String moduleName) {
        if (moduleName == null || moduleName.isBlank()) {
            return "All modules";
        }
        try {
            return of(ApprovalModule.valueOf(moduleName));
        } catch (IllegalArgumentException ex) {
            return moduleName;
        }
    }
}
