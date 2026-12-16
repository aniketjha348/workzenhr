package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.EmployeeFbpAllocationResponse;
import com.workzenhr.modules.payroll.application.FbpCatalogResponse;
import com.workzenhr.modules.payroll.application.FbpAllocationUpsertRequest;
import com.workzenhr.modules.payroll.application.FbpOwnAllocationUpsertRequest;
import com.workzenhr.modules.payroll.application.FbpPlanCreateRequest;
import com.workzenhr.modules.payroll.application.FbpPlanPatchRequest;
import com.workzenhr.modules.payroll.application.FbpPlanResponse;
import com.workzenhr.modules.payroll.application.FbpService;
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
 * Flexible Benefit Plans and employee allocations (payroll config surface,
 * salary-template gates): plan/allocation reads need {@code payroll:read_all},
 * writes need {@code payroll:process}. The ESS pair under
 * {@code /fbp-allocations/me} is session-scoped like the tax-declaration
 * endpoints — the employee always comes from {@code requireEmployeeId()},
 * never from the request — so an employee can read and submit only their
 * own choices. Tenant and actor come from the authenticated session.
 *
 * <p>Compute wiring is deliberately NOT here: {@code computeRun} does not
 * yet read allocations (the assembler hook is documented on
 * {@code FbpCalculator}); proof-of-investment approval for reimbursement
 * heads is likewise a follow-up.</p>
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll")
public class FbpController {

    private final FbpService fbpService;
    private final CurrentUserProvider currentUserProvider;

    public FbpController(FbpService fbpService, CurrentUserProvider currentUserProvider) {
        this.fbpService = fbpService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/fbp-plans")
    public ApiResponse<List<FbpPlanResponse>> listPlans() {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(fbpService.listPlans(actor.tenantId()));
    }

    @PostMapping("/fbp-plans")
    public ApiResponse<FbpPlanResponse> createPlan(@RequestBody FbpPlanCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(fbpService.createPlan(actor.tenantId(), actor.email(), request));
    }

    @GetMapping("/fbp-plans/{planId}")
    public ApiResponse<FbpPlanResponse> getPlan(@PathVariable String planId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(fbpService.getPlan(actor.tenantId(), planId));
    }

    @PatchMapping("/fbp-plans/{planId}")
    public ApiResponse<FbpPlanResponse> updatePlan(@PathVariable String planId,
                                                   @RequestBody FbpPlanPatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(fbpService.updatePlan(actor.tenantId(), actor.email(), planId, request));
    }

    @DeleteMapping("/fbp-plans/{planId}")
    public ApiResponse<FbpPlanResponse> deletePlan(@PathVariable String planId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(fbpService.deletePlan(actor.tenantId(), actor.email(), planId));
    }

    @GetMapping("/fbp-plans/{planId}/allocations")
    public ApiResponse<List<EmployeeFbpAllocationResponse>> listAllocations(
            @PathVariable String planId,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String financialYear) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(fbpService.listAllocations(actor.tenantId(), planId, employeeId, financialYear));
    }

    @PostMapping("/fbp-plans/{planId}/allocations")
    public ApiResponse<EmployeeFbpAllocationResponse> upsertAllocation(
            @PathVariable String planId,
            @RequestBody FbpAllocationUpsertRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(fbpService.upsertAllocation(actor.tenantId(), actor.email(), planId, request));
    }

    @DeleteMapping("/fbp-plans/{planId}/allocations/{allocationId}")
    public ApiResponse<EmployeeFbpAllocationResponse> deleteAllocation(
            @PathVariable String planId,
            @PathVariable String allocationId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(fbpService.deleteAllocation(actor.tenantId(), actor.email(), planId, allocationId));
    }

    @GetMapping("/fbp-allocations/me")
    public ApiResponse<List<EmployeeFbpAllocationResponse>> listOwnAllocations(
            @RequestParam(required = false) String planId,
            @RequestParam(required = false) String financialYear) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(fbpService.listOwnAllocations(
                actor.tenantId(), currentUserProvider.requireEmployeeId(), planId, financialYear));
    }

    /**
     * ESS plan catalog (Wave U1): active tenant plans + live heads for a
     * first allocation pick. Session-forced like the other {@code /me}
     * routes -- tenant session + linked employee only, deliberately NO
     * {@code payroll:read_all} (that is the admin plan list's gate); an
     * unlinked session user gets the same {@code requireEmployeeId()} 400
     * as the own-allocation routes.
     */
    @GetMapping("/fbp-allocations/me/catalog")
    public ApiResponse<List<FbpCatalogResponse>> listOwnCatalog() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(fbpService.listCatalog(
                actor.tenantId(), currentUserProvider.requireEmployeeId()));
    }

    @PostMapping("/fbp-allocations/me")
    public ApiResponse<EmployeeFbpAllocationResponse> upsertOwnAllocation(
            @RequestBody FbpOwnAllocationUpsertRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(fbpService.upsertOwnAllocation(
                actor.tenantId(), currentUserProvider.requireEmployeeId(), actor.email(), request));
    }
}
