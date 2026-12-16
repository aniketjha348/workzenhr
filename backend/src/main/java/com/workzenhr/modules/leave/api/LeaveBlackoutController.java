package com.workzenhr.modules.leave.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.leave.application.CreateLeaveBlackoutRequest;
import com.workzenhr.modules.leave.application.DeleteLeaveTypeResponse;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.modules.leave.application.LeaveBlackoutDTO;
import com.workzenhr.modules.leave.application.LeaveBlackoutService;
import com.workzenhr.modules.leave.application.PatchLeaveBlackoutRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * V16 blackout administration: list for any tenant member (employees need
 * visibility of restricted dates); writes gated by {@code leave:manage_types},
 * the same gate as leave-type administration.
 */
@RestController
@RequestMapping("/api/v1/tenant/leave/blackouts")
@Validated
public class LeaveBlackoutController {

    private final LeaveBlackoutService blackoutService;
    private final ActorContextSupport actorContextSupport;
    private final CurrentUserProvider currentUserProvider;

    public LeaveBlackoutController(LeaveBlackoutService blackoutService,
                                   ActorContextSupport actorContextSupport,
                                   CurrentUserProvider currentUserProvider) {
        this.blackoutService = blackoutService;
        this.actorContextSupport = actorContextSupport;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/leave/blackouts */
    @GetMapping
    public ApiResponse<List<LeaveBlackoutDTO>> list() {
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(blackoutService.listBlackouts(ctx));
    }

    /** POST /api/v1/tenant/leave/blackouts (201) */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LeaveBlackoutDTO> create(
            @Valid @RequestBody CreateLeaveBlackoutRequest body) {
        currentUserProvider.requireTenantUser("leave:manage_types");
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(blackoutService.createBlackout(ctx, body));
    }

    /** PATCH /api/v1/tenant/leave/blackouts/{id} */
    @PatchMapping("/{id}")
    public ApiResponse<LeaveBlackoutDTO> patch(
            @PathVariable String id,
            @Valid @RequestBody PatchLeaveBlackoutRequest body) {
        currentUserProvider.requireTenantUser("leave:manage_types");
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(blackoutService.patchBlackout(ctx, id, body));
    }

    /** DELETE /api/v1/tenant/leave/blackouts/{id} */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteLeaveTypeResponse> delete(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser("leave:manage_types");
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(blackoutService.deleteBlackout(ctx, id));
    }
}
