package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.SalaryComponentCreateRequest;
import com.workzenhr.modules.payroll.application.SalaryComponentPatchRequest;
import com.workzenhr.modules.payroll.application.SalaryComponentResponse;
import com.workzenhr.modules.payroll.application.SalaryComponentService;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Salary component catalogue. Reads need {@code payroll:read_all}, writes need
 * {@code payroll:process}; tenant and actor always come from the session, so
 * the audit trail of a component edit names the real operator.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/salary-components")
public class SalaryComponentController {

    private final SalaryComponentService salaryComponentService;
    private final CurrentUserProvider currentUserProvider;

    public SalaryComponentController(SalaryComponentService salaryComponentService,
                                     CurrentUserProvider currentUserProvider) {
        this.salaryComponentService = salaryComponentService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<SalaryComponentResponse>> listSalaryComponents(
            @RequestParam(required = false) String category) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(salaryComponentService.listSalaryComponentsForActor(
                actor.tenantId(), category));
    }

    @PostMapping
    public ApiResponse<SalaryComponentResponse> createSalaryComponent(
            @RequestBody SalaryComponentCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(salaryComponentService.createSalaryComponentForActor(
                actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/{id}")
    public ApiResponse<SalaryComponentResponse> getSalaryComponent(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(salaryComponentService.getSalaryComponentForActor(actor.tenantId(), id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<SalaryComponentResponse> updateSalaryComponent(
            @PathVariable String id,
            @RequestBody SalaryComponentPatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(salaryComponentService.updateSalaryComponentForActor(
                actor.tenantId(), actor.email(), id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<SalaryComponentResponse> deleteSalaryComponent(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(salaryComponentService.deleteSalaryComponentForActor(
                actor.tenantId(), actor.email(), id));
    }
}
