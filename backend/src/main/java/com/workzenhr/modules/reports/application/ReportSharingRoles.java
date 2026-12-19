package com.workzenhr.modules.reports.application;

import java.util.List;

/**
 * Role codes a saved report can be shared with (issue #114). Custom-role
 * users all carry {@code CUSTOM}, so sharing with it means "any custom role";
 * there is no per-custom-role targeting yet.
 */
public final class ReportSharingRoles {

    public static final List<String> CODES = List.of(
            "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD",
            "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE", "CUSTOM");

    private ReportSharingRoles() {
    }
}
