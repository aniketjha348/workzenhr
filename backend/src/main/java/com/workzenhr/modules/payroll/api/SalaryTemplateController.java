package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.SalaryTemplateCreateRequest;
import com.workzenhr.modules.payroll.application.SalaryTemplatePatchRequest;
import com.workzenhr.modules.payroll.application.SalaryTemplateResponse;
import com.workzenhr.modules.payroll.application.SalaryTemplateService;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Salary templates (payroll presets). Reads need payroll:read_all;
 * create/update/delete need payroll:process. Tenant and actor come from the
 * authenticated session.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/salary-templates")
public class SalaryTemplateController {

    private final SalaryTemplateService salaryTemplateService;
    private final CurrentUserProvider currentUserProvider;

    public SalaryTemplateController(SalaryTemplateService salaryTemplateService,
                                    CurrentUserProvider currentUserProvider) {
        this.salaryTemplateService = salaryTemplateService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<SalaryTemplateResponse>> listSalaryTemplates() {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(salaryTemplateService.listSalaryTemplatesForActor(actor.tenantId()));
    }

    @PostMapping
    public ApiResponse<SalaryTemplateResponse> createSalaryTemplate(
            @RequestBody SalaryTemplateCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(salaryTemplateService.createSalaryTemplateForActor(
                actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/{id}")
    public ApiResponse<SalaryTemplateResponse> getSalaryTemplate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(salaryTemplateService.getSalaryTemplateForActor(actor.tenantId(), id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<SalaryTemplateResponse> updateSalaryTemplate(
            @PathVariable String id,
            @RequestBody SalaryTemplatePatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(salaryTemplateService.updateSalaryTemplateForActor(
                actor.tenantId(), actor.email(), id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<SalaryTemplateResponse> deleteSalaryTemplate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(salaryTemplateService.deleteSalaryTemplateForActor(
                actor.tenantId(), actor.email(), id));
    }
}
