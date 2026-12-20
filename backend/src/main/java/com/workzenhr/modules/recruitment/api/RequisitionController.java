package com.workzenhr.modules.recruitment.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.recruitment.application.JobActorContext;
import com.workzenhr.modules.recruitment.application.RequisitionCreateRequest;
import com.workzenhr.modules.recruitment.application.RequisitionDTO;
import com.workzenhr.modules.recruitment.application.RequisitionListResponse;
import com.workzenhr.modules.recruitment.application.RequisitionPatchRequest;
import com.workzenhr.modules.recruitment.application.RequisitionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/v1/tenant/recruitment/requisitions} (issue #112): headcount
 * requests that feed job openings on approval. Permissions: recruitment:read
 * for the register, recruitment:write for every mutation.
 */
@RestController
@RequestMapping("/api/v1/tenant/recruitment/requisitions")
public class RequisitionController {

    private final RequisitionService requisitionService;
    private final CurrentUserProvider currentUserProvider;

    public RequisitionController(RequisitionService requisitionService,
                                 CurrentUserProvider currentUserProvider) {
        this.requisitionService = requisitionService;
        this.currentUserProvider = currentUserProvider;
    }

    private JobActorContext ctx(String permission) {
        CurrentUser actor = currentUserProvider.requireTenantUser(permission);
        return new JobActorContext(actor.tenantId(), actor.email(), actor.role());
    }

    @GetMapping
    public ApiResponse<RequisitionListResponse> listRequisitions() {
        return ApiResponse.ok(requisitionService.listRequisitions(ctx("recruitment:read")));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RequisitionDTO> createRequisition(
            @Valid @RequestBody RequisitionCreateRequest body) {
        return ApiResponse.ok(requisitionService.createRequisition(ctx("recruitment:write"), body));
    }

    @PatchMapping("/{id}")
    public ApiResponse<RequisitionDTO> patchRequisition(
            @PathVariable String id,
            @Valid @RequestBody RequisitionPatchRequest body) {
        return ApiResponse.ok(requisitionService.patchRequisition(ctx("recruitment:write"), id, body));
    }

    @PostMapping("/{id}/approve")
    public ApiResponse<RequisitionDTO> approveRequisition(
            @PathVariable String id,
            @Valid @RequestBody(required = false) RequisitionPatchRequest body) {
        return ApiResponse.ok(requisitionService.approveRequisition(ctx("recruitment:write"), id, body));
    }

    @PostMapping("/{id}/reject")
    public ApiResponse<RequisitionDTO> rejectRequisition(
            @PathVariable String id,
            @Valid @RequestBody(required = false) RequisitionPatchRequest body) {
        return ApiResponse.ok(requisitionService.rejectRequisition(ctx("recruitment:write"), id, body));
    }

    @PostMapping("/{id}/close")
    public ApiResponse<RequisitionDTO> closeRequisition(@PathVariable String id) {
        return ApiResponse.ok(requisitionService.closeRequisition(ctx("recruitment:write"), id));
    }
}
