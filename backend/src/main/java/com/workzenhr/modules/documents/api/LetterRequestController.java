package com.workzenhr.modules.documents.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.documents.application.LetterActorContext;
import com.workzenhr.modules.documents.application.LetterRequestActionInput;
import com.workzenhr.modules.documents.application.LetterRequestCreateInput;
import com.workzenhr.modules.documents.application.LetterRequestDTO;
import com.workzenhr.modules.documents.application.LetterRequestListQuery;
import com.workzenhr.modules.documents.application.LetterRequestListResponse;
import com.workzenhr.modules.documents.application.LetterRequestService;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Letter-request routes:
 * <pre>
 * GET   /api/v1/tenant/letters/requests        (scope mine default / all)
 * POST  /api/v1/tenant/letters/requests        (perm letters:request; 201)
 * GET   /api/v1/tenant/letters/requests/{id}   (requester or letters:manage)
 * PATCH /api/v1/tenant/letters/requests/{id}   (perm letters:manage: approve/reject/issue)
 * </pre>
 * Actor context (including the creating employee id, mirroring TS
 * {@code requireEmployeeId(ctx)}) comes from the authenticated session;
 * act (approve/reject/issue) additionally requires {@code letters:manage}
 * (enforced here and again in the service — audit C-1).
 */
@RestController
@RequestMapping("/api/v1/tenant/letters/requests")
public class LetterRequestController {

    private static final String MANAGE = "letters:manage";

    private final LetterRequestService letterRequestService;
    private final CurrentUserProvider currentUserProvider;
    private final TenantProfilePort tenantProfilePort;

    public LetterRequestController(LetterRequestService letterRequestService, CurrentUserProvider currentUserProvider, TenantProfilePort tenantProfilePort) {
        this.letterRequestService = letterRequestService;
        this.currentUserProvider = currentUserProvider;
        this.tenantProfilePort = tenantProfilePort;
    }

    /** GET — scope "mine" default; "all" needs letters:manage, otherwise silently scoped to the caller. */
    @GetMapping
    public ApiResponse<LetterRequestListResponse> list(
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {

        LetterActorContext ctx = context();
        LetterRequestListQuery query = new LetterRequestListQuery(scope, status, page, pageSize);
        return ApiResponse.ok(letterRequestService.listLetterRequests(ctx, query));
    }

    /** POST (perm letters:request + employee profile; 201). New requests are always PENDING. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LetterRequestDTO> create(
            @RequestBody LetterRequestCreateInput input) {

        LetterActorContext ctx = context("letters:request");
        return ApiResponse.ok(letterRequestService.createLetterRequest(ctx, ctx.employeeId(), input));
    }

    /** GET /{id} — the requester or any letters:manage user. */
    @GetMapping("/{id}")
    public ApiResponse<LetterRequestDTO> get(
            @PathVariable String id) {

        LetterActorContext ctx = context();
        return ApiResponse.ok(letterRequestService.getLetterRequest(ctx, id));
    }

    /** PATCH /{id} (perm letters:manage) — approve/reject/issue. */
    @PatchMapping("/{id}")
    public ApiResponse<LetterRequestDTO> act(
            @PathVariable String id,
            @RequestBody LetterRequestActionInput input) {

        LetterActorContext ctx = context(MANAGE);
        return ApiResponse.ok(letterRequestService.actOnLetterRequest(ctx, id, input));
    }

    private LetterActorContext context() {
        return contextFor(currentUserProvider.requireTenantUser());
    }

    private LetterActorContext context(String requiredPermission) {
        return contextFor(currentUserProvider.requireTenantUser(requiredPermission));
    }

    private LetterActorContext contextFor(CurrentUser actor) {
        String tenantName = tenantProfilePort.findById(actor.tenantId())
                .map(TenantProfile::name)
                .orElse(null);
        return new LetterActorContext(
                actor.tenantId(), actor.email(), actor.role(), tenantName,
                actor.permissions() == null ? java.util.List.of() : actor.permissions(),
                actor.employeeId() == null || actor.employeeId().isBlank() ? null : actor.employeeId());
    }

    private static List<String> parsePermissions(String permissions) {
        if (permissions == null || permissions.isBlank()) {
            return List.of();
        }
        return Arrays.stream(permissions.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
