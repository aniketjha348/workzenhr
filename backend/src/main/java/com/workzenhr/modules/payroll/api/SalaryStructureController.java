package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.SalaryStructureCreateRequest;
import com.workzenhr.modules.payroll.application.SalaryStructureResponse;
import com.workzenhr.modules.payroll.application.SalaryStructureService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Employee salary structures. Tenant and actor come from the authenticated
 * session; listing needs {@code payroll:read_all}, assigning a structure needs
 * {@code payroll:process} (it changes what a payroll run would pay).
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/structures")
public class SalaryStructureController {

    private final SalaryStructureService salaryStructureService;
    private final CurrentUserProvider currentUserProvider;

    public SalaryStructureController(SalaryStructureService salaryStructureService,
                                     CurrentUserProvider currentUserProvider) {
        this.salaryStructureService = salaryStructureService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<SalaryStructureResponse>> listSalaryStructures(
            @RequestParam(required = false) String employeeId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(salaryStructureService.listSalaryStructures(actor.tenantId(), employeeId));
    }

    @PostMapping
    public ApiResponse<SalaryStructureResponse> createSalaryStructure(
            @RequestBody SalaryStructureCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(salaryStructureService.createSalaryStructure(
                actor.tenantId(), actor.email(), request));
    }
}
