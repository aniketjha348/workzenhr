package com.workzenhr.modules.leave.api;
import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.leave.application.CreateLeaveTypeRequest;
import com.workzenhr.modules.leave.application.DeleteLeaveTypeResponse;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.modules.leave.application.LeaveTypeListResponse;
import com.workzenhr.modules.leave.application.LeaveTypeResponse;
import com.workzenhr.modules.leave.application.LeaveTypeService;
import com.workzenhr.modules.leave.application.PatchLeaveTypeRequest;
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

/**
 * Port of api/leave/types/route.ts + api/leave/types/[id]/route.ts.
 * TS gates (feature leave, perm leave:manage_types on writes,
 * maintenance gate) are enforced by the future auth/tenant layer +
 * service impl; see LeaveTypeService javadoc.
 */
@RestController
@RequestMapping("/api/v1/tenant/leave/types")
@Validated
public class LeaveTypeController {

    private final LeaveTypeService leaveTypeService;
    private final ActorContextSupport actorContextSupport;
    private final CurrentUserProvider currentUserProvider;

    public LeaveTypeController(LeaveTypeService leaveTypeService,
                               ActorContextSupport actorContextSupport,
                              CurrentUserProvider currentUserProvider) {
        this.leaveTypeService = leaveTypeService;
        this.actorContextSupport = actorContextSupport;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/leave/types */
    @GetMapping
    public ApiResponse<LeaveTypeListResponse> list() {
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(leaveTypeService.listLeaveTypes(ctx));
    }

    /** POST /api/v1/tenant/leave/types (201) */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LeaveTypeResponse> create(
            @Valid @RequestBody CreateLeaveTypeRequest body) {
        currentUserProvider.requireTenantUser("leave:manage_types");
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(leaveTypeService.createLeaveType(ctx, body));
    }

    /** PATCH /api/v1/tenant/leave/types/{id} */
    @PatchMapping("/{id}")
    public ApiResponse<LeaveTypeResponse> patch(
            @PathVariable String id,
            @Valid @RequestBody PatchLeaveTypeRequest body) {
        currentUserProvider.requireTenantUser("leave:manage_types");
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(leaveTypeService.patchLeaveType(ctx, id, body));
    }

    /** DELETE /api/v1/tenant/leave/types/{id} */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteLeaveTypeResponse> delete(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser("leave:manage_types");
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(leaveTypeService.deleteLeaveType(ctx, id));
    }
}
