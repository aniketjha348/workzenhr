package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.ExitCancelRequestDto;
import com.workzenhr.modules.lifecycle.application.ExitDetailResponseDto;
import com.workzenhr.modules.lifecycle.application.ExitInitiateRequestDto;
import com.workzenhr.modules.lifecycle.application.ExitListResponseDto;
import com.workzenhr.modules.lifecycle.application.ExitResponseDto;
import com.workzenhr.modules.lifecycle.application.ExitService;
import com.workzenhr.modules.lifecycle.application.ExitSettleRequestDto;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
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
 * /api/v1/tenant/lifecycle/exits — register + initiate, detail + cancel,
 * settle. Port of {@code modules/lifecycle/api/lifecycle/exits/route.ts},
 * {@code exits/[id]/route.ts} and {@code exits/[id]/settle/route.ts}
 * (perm lifecycle:manage). The Full &amp; Final preview is embedded in the
 * GET detail response (no standalone TS preview route).
 */
@RestController
@RequestMapping("/api/v1/tenant/lifecycle/exits")
public class ExitController {

    private final ExitService exitService;
    private final CurrentUserProvider currentUserProvider;

    public ExitController(ExitService exitService, CurrentUserProvider currentUserProvider) {
        this.exitService = exitService;
        this.currentUserProvider = currentUserProvider;
    }

    private LifecycleActorContext ctx() {
        CurrentUser actor = currentUserProvider.requireTenantUser("lifecycle:manage");
        return new LifecycleActorContext(actor.tenantId(), actor.email(), actor.role());
    }

    @GetMapping
    public ApiResponse<ExitListResponseDto> listExits() {
        return ApiResponse.ok(exitService.listExits(ctx()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ExitResponseDto> initiateExit(
            @Valid @RequestBody ExitInitiateRequestDto body) {
        return ApiResponse.ok(exitService.initiateExit(ctx(), body));
    }

    @GetMapping("/{id}")
    public ApiResponse<ExitDetailResponseDto> getExitDetail(
            @PathVariable String id) {
        return ApiResponse.ok(exitService.getExitDetail(ctx(), id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<ExitResponseDto> cancelExit(
            @PathVariable String id,
            @Valid @RequestBody ExitCancelRequestDto body) {
        return ApiResponse.ok(exitService.cancelExit(ctx(), id, body));
    }

    @PostMapping("/{id}/settle")
    public ApiResponse<ExitResponseDto> settleExit(
            @PathVariable String id,
            @Valid @RequestBody ExitSettleRequestDto body) {
        return ApiResponse.ok(exitService.settleExit(ctx(), id, body));
    }
}
