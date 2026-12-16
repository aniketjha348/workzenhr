package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.ExitFlowConfigCreateRequestDto;
import com.workzenhr.modules.lifecycle.application.ExitFlowConfigListResponseDto;
import com.workzenhr.modules.lifecycle.application.ExitFlowConfigPatchRequestDto;
import com.workzenhr.modules.lifecycle.application.ExitFlowConfigResponseDto;
import com.workzenhr.modules.lifecycle.application.ExitFlowConfigService;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.OkDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/lifecycle/exit-flows — per-exit-type clearance flow CRUD
 * (perm lifecycle:manage), mirroring the template endpoints.
 */
@RestController
@RequestMapping("/api/v1/tenant/lifecycle/exit-flows")
public class ExitFlowConfigController {

    private final ExitFlowConfigService flowService;
    private final CurrentUserProvider currentUserProvider;

    public ExitFlowConfigController(ExitFlowConfigService flowService,
                                    CurrentUserProvider currentUserProvider) {
        this.flowService = flowService;
        this.currentUserProvider = currentUserProvider;
    }

    private LifecycleActorContext ctx() {
        CurrentUser actor = currentUserProvider.requireTenantUser("lifecycle:manage");
        return new LifecycleActorContext(actor.tenantId(), actor.email(), actor.role());
    }

    @GetMapping
    public ApiResponse<ExitFlowConfigListResponseDto> listFlows() {
        return ApiResponse.ok(flowService.listFlows(ctx()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ExitFlowConfigResponseDto> createFlow(
            @Valid @RequestBody ExitFlowConfigCreateRequestDto body) {
        return ApiResponse.ok(flowService.createFlow(ctx(), body));
    }

    @PatchMapping("/{id}")
    public ApiResponse<ExitFlowConfigResponseDto> patchFlow(
            @PathVariable String id, @Valid @RequestBody ExitFlowConfigPatchRequestDto body) {
        return ApiResponse.ok(flowService.patchFlow(ctx(), id, body));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<OkDto> deleteFlow(@PathVariable String id) {
        return ApiResponse.ok(flowService.deleteFlow(ctx(), id));
    }
}
