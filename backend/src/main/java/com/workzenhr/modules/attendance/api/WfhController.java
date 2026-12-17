package com.workzenhr.modules.attendance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.attendance.application.WfhActionRequest;
import com.workzenhr.modules.attendance.application.WfhActorContext;
import com.workzenhr.modules.attendance.application.WfhCreateRequest;
import com.workzenhr.modules.attendance.application.WfhDecisionResponse;
import com.workzenhr.modules.attendance.application.WfhListResponse;
import com.workzenhr.modules.attendance.application.WfhPolicyResponse;
import com.workzenhr.modules.attendance.application.WfhPolicyUpdateRequest;
import com.workzenhr.modules.attendance.application.WfhQuery;
import com.workzenhr.modules.attendance.application.WfhRequestResponse;
import com.workzenhr.modules.attendance.application.WfhService;
import com.workzenhr.modules.attendance.domain.WfhStatus;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/attendance/wfh (V52, issue #64). Create requires
 * {@code attendance:request_wfh}; list self-scopes to the session employee
 * unless the caller holds {@code attendance:read_all} or
 * {@code attendance:approve_wfh}; decisions are authorised by the service
 * (approval chain actor or {@code attendance:approve_wfh}); policy changes
 * require {@code settings:manage}. Actor identity comes from the session only.
 */
@RestController
@RequestMapping("/api/v1/tenant/attendance/wfh")
public class WfhController {

    private static final String REQUEST_PERMISSION = "attendance:request_wfh";
    private static final String POLICY_PERMISSION = "settings:manage";

    private final WfhService wfhService;
    private final CurrentUserProvider currentUserProvider;

    public WfhController(WfhService wfhService, CurrentUserProvider currentUserProvider) {
        this.wfhService = wfhService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/requests")
    public ApiResponse<WfhListResponse> listRequests(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) WfhStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        WfhActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(wfhService.listRequests(context, new WfhQuery(scope, status, page, pageSize)));
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WfhRequestResponse> createRequest(@Valid @RequestBody WfhCreateRequest request) {
        CurrentUser user = currentUserProvider.requireTenantUser(REQUEST_PERMISSION);
        WfhActorContext context = context(user);
        return ApiResponse.ok(wfhService.createRequest(context, request));
    }

    @PatchMapping("/requests/{id}")
    public ApiResponse<WfhDecisionResponse> decideRequest(
            @PathVariable String id,
            @Valid @RequestBody WfhActionRequest request) {
        WfhActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(wfhService.decideRequest(context, id, request));
    }

    @GetMapping("/policy")
    public ApiResponse<WfhPolicyResponse> getPolicy() {
        WfhActorContext context = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(wfhService.getPolicy(context));
    }

    @PutMapping("/policy")
    public ApiResponse<WfhPolicyResponse> updatePolicy(@Valid @RequestBody WfhPolicyUpdateRequest request) {
        WfhActorContext context = context(currentUserProvider.requireTenantUser(POLICY_PERMISSION));
        return ApiResponse.ok(wfhService.updatePolicy(context, request));
    }

    private static WfhActorContext context(CurrentUser user) {
        return new WfhActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : user.permissions());
    }
}
