package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.PageResponse;
import com.workzenhr.modules.payroll.application.PayslipArrearsResponse;
import com.workzenhr.modules.payroll.application.PayslipResponse;
import com.workzenhr.modules.payroll.application.PayslipService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payslip reads. The session supplies the tenant and the caller's linked
 * employee; this controller computes the AUTHORIZED effective employee from
 * permissions (audit H-3, mirroring TaxProfileController) and the service
 * stays param-only: {@code null} = authorized workspace scope,
 * non-null = that employee only. A forged {@code X-Employee-Id} can no
 * longer request someone else's payslip, and an unlinked login without
 * {@code payroll:read_all} gets the standard {@code requireEmployeeId()}
 * error instead of falling through to a workspace-wide list.
 *
 * <p>Effective-scope rules: {@code payroll:read_all} (or wildcard)
 * holders pass {@code null} for {@code scope=all}, a run-scoped read, or a
 * default (no-scope) read; explicit {@code mine}/{@code self} narrows a
 * linked holder to their own id (an unlinked holder has no self to narrow
 * to and keeps the authorized workspace — see PayslipControllerTest).
 * Non-privileged callers are always bound to their session employee;
 * {@code runId} and {@code scope} pass through to the service unchanged.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/payslips")
public class PayslipController {

    private final PayslipService payslipService;
    private final CurrentUserProvider currentUserProvider;

    public PayslipController(PayslipService payslipService, CurrentUserProvider currentUserProvider) {
        this.payslipService = payslipService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<PageResponse<PayslipResponse>> listPayslips(
            @RequestParam(required = false) String runId,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        String employee = effectiveListEmployee(actor, scope);
        // Employee 360°: payroll:read_all holders can narrow a workspace-wide
        // (or run-scoped) list to one employee with ?employeeId=. Ignored for
        // an explicit self scope and for callers bound to their own employee.
        if (employee == null && !isSelfScope(scope) && holdsReadAll(actor)
                && employeeId != null && !employeeId.isBlank()) {
            employee = employeeId.trim();
        }
        return ApiResponse.ok(payslipService.listPayslipsForActor(
                actor.tenantId(), employee, runId, scope, page, pageSize));
    }

    @GetMapping("/{id}")
    public ApiResponse<PayslipResponse> getPayslip(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(payslipService.getPayslipForActor(
                actor.tenantId(), effectiveSingleEmployee(actor), id));
    }

    /**
     * Wave F5: arrears breakup folded into this payslip (component deltas by
     * past period + the per-period {@code __STATUTORY__} JSON summary).
     * Same gate as {@link #getPayslip}: {@code payroll:read_all} holders
     * pass {@code null} (any payslip); everyone else is bound to their
     * session employee, so reading another employee's payslip id gets the
     * same 404 as the payslip read itself.
     */
    @GetMapping("/{id}/arrears")
    public ApiResponse<PayslipArrearsResponse> getPayslipArrears(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(payslipService.getPayslipArrearsForActor(
                actor.tenantId(), effectiveSingleEmployee(actor), id));
    }

    /**
     * List scope: privileged callers default to the authorized workspace
     * ({@code null}) except for explicit mine/self, which narrows a linked
     * caller to their own id (unlinked privileged callers keep {@code null}).
     * Non-privileged callers are bound to their session employee.
     */
    private String effectiveListEmployee(CurrentUser actor, String scope) {
        if (holdsReadAll(actor)) {
            if (isSelfScope(scope)) {
                return linkedEmployeeId(actor);
            }
            return null;
        }
        return sessionEmployeeId(actor);
    }

    /** Single-payslip scope: privileged = any ({@code null}), else session employee. */
    private String effectiveSingleEmployee(CurrentUser actor) {
        return holdsReadAll(actor) ? null : sessionEmployeeId(actor);
    }

    /** Session employee id, delegating to requireEmployeeId() (standard error) when unlinked. */
    private String sessionEmployeeId(CurrentUser actor) {
        String linked = linkedEmployeeId(actor);
        return linked != null ? linked : currentUserProvider.requireEmployeeId();
    }

    private static String linkedEmployeeId(CurrentUser actor) {
        String employeeId = actor.employeeId();
        return employeeId != null && !employeeId.isBlank() ? employeeId : null;
    }

    private static boolean isSelfScope(String scope) {
        if (scope == null) {
            return false;
        }
        String value = scope.trim();
        return "mine".equalsIgnoreCase(value) || "self".equalsIgnoreCase(value);
    }

    /** Non-requiring permission check (mirrors TaxProfileController.holdsPayrollProcess): "*" holds everything. */
    private static boolean holdsReadAll(CurrentUser actor) {
        List<String> permissions = actor.permissions() == null ? List.of() : actor.permissions();
        return permissions.contains("*") || permissions.contains("payroll:read_all");
    }
}
