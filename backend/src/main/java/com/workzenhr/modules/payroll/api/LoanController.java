package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.EmployeeLoanDetailResponse;
import com.workzenhr.modules.payroll.application.EmployeeLoanResponse;
import com.workzenhr.modules.payroll.application.LoanCreateRequest;
import com.workzenhr.modules.payroll.application.LoanService;
import com.workzenhr.modules.payroll.application.LoanSettleRequest;
import com.workzenhr.modules.payroll.application.PageResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Employee loans. Tenant and actor come from the session (master prompt
 * §5.1/§8). Listing a loan register and reading one loan need
 * {@code payroll:read_all}; requesting and cancelling are self-service and
 * available to any signed-in user (the service ties the loan to the actor);
 * approving and settling need {@code payroll:approve} because they move money.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/loans")
public class LoanController {

    private final LoanService loanService;
    private final CurrentUserProvider currentUserProvider;

    public LoanController(LoanService loanService, CurrentUserProvider currentUserProvider) {
        this.loanService = loanService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<PageResponse<EmployeeLoanResponse>> listEmployeeLoans(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(loanService.listEmployeeLoans(
                actor.tenantId(), status, employeeId, page, pageSize));
    }

    @PostMapping
    public ApiResponse<EmployeeLoanResponse> createEmployeeLoan(@RequestBody LoanCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(loanService.createEmployeeLoan(actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/{id}")
    public ApiResponse<EmployeeLoanDetailResponse> getEmployeeLoan(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(loanService.getEmployeeLoan(actor.tenantId(), id));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<EmployeeLoanResponse> cancelEmployeeLoan(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(loanService.cancelEmployeeLoan(actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/approve")
    public ApiResponse<EmployeeLoanResponse> approveEmployeeLoan(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:approve");
        return ApiResponse.ok(loanService.approveEmployeeLoan(actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/settle")
    public ApiResponse<EmployeeLoanResponse> settleEmployeeLoan(
            @PathVariable String id,
            @RequestBody LoanSettleRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:approve");
        return ApiResponse.ok(loanService.settleEmployeeLoan(
                actor.tenantId(), actor.email(), id, request));
    }
}
