package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.PageResponse;
import com.workzenhr.modules.payroll.application.PayslipArrearsResponse;
import com.workzenhr.modules.payroll.application.PayslipResponse;
import com.workzenhr.modules.payroll.application.PayslipService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payslip reads. The session supplies the tenant and the caller's linked
 * employee; {@code payslipService} applies the scope rules (self-service sees
 * only their own payslips, payroll readers see the workspace). A forged
 * {@code X-Employee-Id} can no longer request someone else's payslip.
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
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(payslipService.listPayslipsForActor(
                actor.tenantId(), actor.employeeId(), runId, scope, page, pageSize));
    }

    @GetMapping("/{id}")
    public ApiResponse<PayslipResponse> getPayslip(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(payslipService.getPayslipForActor(actor.tenantId(), actor.employeeId(), id));
    }

    /**
     * Wave F5: arrears breakup folded into this payslip (component deltas by
     * past period + the per-period {@code __STATUTORY__} JSON summary).
     * Same gate as {@link #getPayslip}: tenant session, no
     * {@code payroll:read_all} requirement — the service applies the
     * self-scope (a scoped caller reading another employee's payslip id
     * gets the same 404 as the payslip read itself).
     */
    @GetMapping("/{id}/arrears")
    public ApiResponse<PayslipArrearsResponse> getPayslipArrears(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(payslipService.getPayslipArrearsForActor(actor.tenantId(), actor.employeeId(), id));
    }
}
