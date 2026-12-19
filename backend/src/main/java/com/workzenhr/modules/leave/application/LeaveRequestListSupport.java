package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;

/**
 * List-scope planning for {@code listLeaveRequests}, extracted from
 * {@link LeaveRequestServiceImpl} without behaviour change: scope/status
 * defaults, pagination clamping, the mine-employee resolution, the
 * leave:read_all gate for team/all, and team = caller + direct reports
 * (resolved via the employees directory port; without it the team
 * degrades to the caller's own rows, and a team query without an employee
 * profile degenerates to all — both exactly as before). The facade keeps
 * the read-only transactional method and executes the repository query
 * selected by the returned {@link Plan}.
 */
final class LeaveRequestListSupport {

    private LeaveRequestListSupport() {
    }

    /**
     * Resolved list query. {@code mineEmployeeId} is set for mine scope;
     * {@code teamIds} is set only for team scope with an employee profile
     * (null = the all-rows repository path, as in the original branching).
     */
    record Plan(String scope, String status, int page, int pageSize,
                String mineEmployeeId, Collection<String> teamIds) {
    }

    static Plan plan(String tenantId, LeaveActorContext ctx, String mineEmployeeId,
                     LeaveRequestListQuery query, ObjectProvider<EmployeeDirectoryPort> employeeDirectory) {
        String scope = query == null || query.scope() == null ? "mine" : query.scope();
        String status = query == null ? null : query.status();
        int page = query == null || query.page() == null || query.page() < 1 ? 1 : query.page();
        int pageSize = query == null || query.pageSize() == null || query.pageSize() < 1 ? 15 : query.pageSize();
        if (pageSize > 100) {
            pageSize = 100;
        }
        if ("mine".equals(scope)) {
            String employeeId = mineEmployeeId != null && !mineEmployeeId.isBlank()
                    ? mineEmployeeId : ctx.employeeId();
            if (employeeId == null || employeeId.isBlank()) {
                throw new BusinessException("Your account is not linked to an employee profile.");
            }
            return new Plan(scope, status, page, pageSize, employeeId, null);
        }
        if ("team".equals(scope) || "all".equals(scope)) {
            if (!LeaveBalanceServiceImpl.hasPermission(ctx, "leave:read_all")) {
                throw new BusinessException("You do not have permission to view other employees' leave requests.");
            }
            // Employee 360°: read_all holders can narrow team/all to one employee.
            String employeeFilter = query.employeeId() == null ? null : query.employeeId().trim();
            if (employeeFilter != null && !employeeFilter.isEmpty()) {
                return new Plan(scope, status, page, pageSize, employeeFilter, null);
            }
            Collection<String> teamIds = null;
            if ("team".equals(scope) && ctx.employeeId() != null && !ctx.employeeId().isBlank()) {
                // TS: the caller's own requests plus their direct reports
                // (resolved via the employees directory port — the leave module
                // may not import employees). Without the port (unit tests or a
                // deployment missing the adapter) the team degrades to the
                // caller's own rows — a safe subset always visible to them.
                teamIds = new HashSet<>();
                teamIds.add(ctx.employeeId());
                EmployeeDirectoryPort directory = employeeDirectory == null ? null : employeeDirectory.getIfAvailable();
                if (directory != null) {
                    List<String> reports = directory.directReportIds(tenantId, ctx.employeeId());
                    if (reports != null) {
                        for (String reportId : reports) {
                            if (reportId != null && !reportId.isBlank()) {
                                teamIds.add(reportId);
                            }
                        }
                    }
                }
            }
            // scope=all, or team without an employee profile (TS: degenerates to all).
            return new Plan(scope, status, page, pageSize, null, teamIds);
        }
        throw new BusinessException("Unknown leave request scope: " + scope);
    }
}
