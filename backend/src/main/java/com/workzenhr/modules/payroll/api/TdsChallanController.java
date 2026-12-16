package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.TdsChallanCreateRequest;
import com.workzenhr.modules.payroll.application.TdsChallanPatchRequest;
import com.workzenhr.modules.payroll.application.TdsChallanResponse;
import com.workzenhr.modules.payroll.application.TdsChallanService;
import com.workzenhr.modules.payroll.application.TdsChallansListResponse;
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
 * TDS challans (statutory remittances). Reads need payroll:read_all; create,
 * patch and delete need payroll:process. Tenant and actor come from the session,
 * so a challan can no longer be filed under another workspace or attributed to
 * an actor supplied by the client.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/tds-challans")
public class TdsChallanController {

    private final TdsChallanService tdsChallanService;
    private final CurrentUserProvider currentUserProvider;

    public TdsChallanController(TdsChallanService tdsChallanService,
                                CurrentUserProvider currentUserProvider) {
        this.tdsChallanService = tdsChallanService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<TdsChallansListResponse> listTdsChallans(
            @RequestParam(required = false) String financialYear,
            @RequestParam(required = false) Integer quarter) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(tdsChallanService.listTdsChallansWithTotals(
                actor.tenantId(), financialYear, quarter));
    }

    @PostMapping
    public ApiResponse<TdsChallanResponse> createTdsChallan(
            @RequestBody TdsChallanCreateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(tdsChallanService.createTdsChallan(
                actor.tenantId(), actor.email(), request));
    }

    @PatchMapping("/{id}")
    public ApiResponse<TdsChallanResponse> patchTdsChallan(
            @PathVariable String id,
            @RequestBody TdsChallanPatchRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(tdsChallanService.patchTdsChallan(
                actor.tenantId(), actor.email(), id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<TdsChallanResponse> deleteTdsChallan(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(tdsChallanService.deleteTdsChallan(
                actor.tenantId(), actor.email(), id));
    }
}
