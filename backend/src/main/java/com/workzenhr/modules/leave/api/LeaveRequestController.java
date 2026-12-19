package com.workzenhr.modules.leave.api;
import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.application.CreateLeaveRequestRequest;
import com.workzenhr.modules.leave.application.CreateLeaveRequestResponse;
import com.workzenhr.modules.leave.application.LeaveActorContext;
import com.workzenhr.modules.leave.application.LeaveRequestActionRequest;
import com.workzenhr.modules.leave.application.LeaveRequestDecisionResponse;
import com.workzenhr.modules.leave.application.LeaveRequestListQuery;
import com.workzenhr.modules.leave.application.LeaveRequestListResponse;
import com.workzenhr.modules.leave.application.LeaveRequestService;
import com.workzenhr.modules.leave.application.LeavePreviewRequest;
import com.workzenhr.modules.leave.application.LeavePreviewResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of api/leave/requests/route.ts + api/leave/requests/[id]/route.ts.
 * TS gates (feature leave; perm leave:request on create; maintenance
 * gate on writes) belong to the future auth/tenant layer + service impl.
 */
@RestController
@RequestMapping("/api/v1/tenant/leave/requests")
@Validated
public class LeaveRequestController {

    private final LeaveRequestService leaveRequestService;
    private final ActorContextSupport actorContextSupport;
    private final CurrentUserProvider currentUserProvider;

    public LeaveRequestController(LeaveRequestService leaveRequestService,
                                  ActorContextSupport actorContextSupport,
                              CurrentUserProvider currentUserProvider) {
        this.leaveRequestService = leaveRequestService;
        this.actorContextSupport = actorContextSupport;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/leave/requests?scope=&amp;status=&amp;employeeId=&amp;page=&amp;pageSize= */
    @GetMapping
    public ApiResponse<LeaveRequestListResponse> list(
            @RequestParam(required = false) @Pattern(regexp = "mine|team|all") String scope,
            @RequestParam(required = false)
                    @Pattern(regexp = "PENDING|APPROVED|REJECTED|CANCELLED") String status,
            @RequestParam(required = false) @Min(1) Integer page,
            @RequestParam(required = false) @Min(1) @Max(100) Integer pageSize,
            @RequestParam(required = false) @Size(max = 64) String employeeId) {
        LeaveActorContext ctx = actorContextSupport.fromSession();
        LeaveRequestListQuery query = new LeaveRequestListQuery(scope, status, page, pageSize, employeeId);
        // TS route resolves requireEmployeeId(ctx) for scope=mine only.
        String effectiveScope = scope == null ? "mine" : scope;
        String mineEmployeeId = null;
        if ("mine".equals(effectiveScope)) {
            if (ctx.employeeId() == null) {
                throw new BusinessException("Your account is not linked to an employee profile.");
            }
            mineEmployeeId = ctx.employeeId();
        }
        return ApiResponse.ok(leaveRequestService.listLeaveRequests(ctx, mineEmployeeId, query));
    }

    /** POST /api/v1/tenant/leave/requests (201) */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CreateLeaveRequestResponse> create(
            @Valid @RequestBody CreateLeaveRequestRequest body) {
        currentUserProvider.requireTenantUser("leave:request");
        LeaveActorContext ctx = actorContextSupport.fromSession();
        if (ctx.employeeId() == null) {
            throw new BusinessException("Your account is not linked to an employee profile.");
        }
        return ApiResponse.ok(leaveRequestService.createLeaveRequest(ctx, ctx.employeeId(), body));
    }

    /** POST /api/v1/tenant/leave/requests/preview - read-only eligibility preview. */
    @PostMapping("/preview")
    public ApiResponse<LeavePreviewResponse> preview(@Valid @RequestBody LeavePreviewRequest body) {
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(leaveRequestService.previewLeaveRequest(ctx, ctx.employeeId(), body));
    }

    /** PATCH /api/v1/tenant/leave/requests/{id} - approve / reject / cancel */
    @PatchMapping("/{id}")
    public ApiResponse<LeaveRequestDecisionResponse> decide(
            @PathVariable String id,
            @Valid @RequestBody LeaveRequestActionRequest body) {
        LeaveActorContext ctx = actorContextSupport.fromSession();
        return ApiResponse.ok(leaveRequestService.decideLeaveRequest(ctx, id, body));
    }
}
