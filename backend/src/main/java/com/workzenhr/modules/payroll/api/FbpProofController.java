package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.FbpProofResponse;
import com.workzenhr.modules.payroll.application.FbpProofReviewRequest;
import com.workzenhr.modules.payroll.application.FbpProofService;
import com.workzenhr.modules.payroll.application.FbpProofSubmitRequest;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Employee FBP proofs (payroll config surface, slice T1): ESS submit/list
 * under {@code /fbp-proofs/me} is session-scoped like the tax-declaration
 * and own-allocation endpoints — the employee always comes from
 * {@code requireEmployeeId()}, never from the request. The HR queue list
 * needs {@code payroll:read_all}; approve/reject need
 * {@code payroll:process}. Tenant and actor come from the authenticated
 * session. Compute-time gating of the TDS exemption lives in
 * {@code PayrollRunComputeAssembler.applyFbp}, not here.
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll")
public class FbpProofController {

    private final FbpProofService fbpProofService;
    private final CurrentUserProvider currentUserProvider;

    public FbpProofController(FbpProofService fbpProofService, CurrentUserProvider currentUserProvider) {
        this.fbpProofService = fbpProofService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/fbp-proofs/me")
    public ApiResponse<List<FbpProofResponse>> listOwnProofs(
            @RequestParam(required = false) String financialYear) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(fbpProofService.listOwnProofs(
                actor.tenantId(), currentUserProvider.requireEmployeeId(), financialYear));
    }

    @PostMapping("/fbp-proofs/me")
    public ApiResponse<FbpProofResponse> submitOwnProof(@RequestBody FbpProofSubmitRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(fbpProofService.submitOwnProof(
                actor.tenantId(), currentUserProvider.requireEmployeeId(), actor.email(), request));
    }

    @GetMapping("/fbp-proofs")
    public ApiResponse<List<FbpProofResponse>> listProofs(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String financialYear,
            @RequestParam(required = false) String status) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(fbpProofService.listProofs(actor.tenantId(), employeeId, financialYear, status));
    }

    @PostMapping("/fbp-proofs/{proofId}/approve")
    public ApiResponse<FbpProofResponse> approveProof(@PathVariable String proofId,
                                                      @RequestBody(required = false) FbpProofReviewRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(fbpProofService.approveProof(actor.tenantId(), actor.email(), proofId, request));
    }

    @PostMapping("/fbp-proofs/{proofId}/reject")
    public ApiResponse<FbpProofResponse> rejectProof(@PathVariable String proofId,
                                                     @RequestBody(required = false) FbpProofReviewRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(fbpProofService.rejectProof(actor.tenantId(), actor.email(), proofId, request));
    }
}
