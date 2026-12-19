package com.workzenhr.modules.employees.api;
import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.EssResponse;
import com.workzenhr.modules.employees.application.EssService;
import com.workzenhr.modules.employees.application.EssTeamResponse;
import com.workzenhr.modules.employees.application.ProfileChangeRequestCreate;
import com.workzenhr.modules.employees.application.ProfileChangeRequestDTO;
import com.workzenhr.modules.employees.application.ProfileChangeRequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Real path from src/app/api/v1/tenant/ess/route.ts. Any tenant user with an
 * employee profile; strictly self-scoped (service uses ctx.employeeId).
 *
 * <p>Profile change requests (issue #108) live under the same self-service
 * prefix: the employee proposes edits to their own profile, which HR decides.
 * The service never trusts a client employee id for these routes.
 */
@RestController
@RequestMapping("/api/v1/tenant/ess")
public class EssController {

    private final EssService essService;
    private final ProfileChangeRequestService profileChangeRequestService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public EssController(EssService essService,
                         ProfileChangeRequestService profileChangeRequestService,
                         EmployeeActorContextResolver actorContextResolver,
                         CurrentUserProvider currentUserProvider) {
        this.essService = essService;
        this.profileChangeRequestService = profileChangeRequestService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/ess — self-service workspace aggregate. */
    @GetMapping
    public ApiResponse<EssResponse> getEss() {
        currentUserProvider.requireTenantUser();
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(essService.getEss(ctx));
    }

    /**
     * GET /api/v1/tenant/ess/team — MSS team pulse for the caller's direct
     * reports: roster, today's attendance (permission-gated), on-leave and
     * pending leave counts. Empty for non-managers.
     */
    @GetMapping("/team")
    public ApiResponse<EssTeamResponse> getTeam() {
        currentUserProvider.requireTenantUser();
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(essService.getTeam(ctx));
    }

    /** GET /api/v1/tenant/ess/profile-change-requests — the caller's own requests. */
    @GetMapping("/profile-change-requests")
    public ApiResponse<List<ProfileChangeRequestDTO>> listOwnProfileChangeRequests() {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(profileChangeRequestService.listOwn(actorContextResolver.resolve()));
    }

    /** POST /api/v1/tenant/ess/profile-change-requests — propose profile edits. */
    @PostMapping("/profile-change-requests")
    public ResponseEntity<ApiResponse<ProfileChangeRequestDTO>> createProfileChangeRequest(
            @Valid @RequestBody ProfileChangeRequestCreate body) {
        currentUserProvider.requireTenantUser();
        ProfileChangeRequestDTO created = profileChangeRequestService
                .createOwn(actorContextResolver.resolve(), body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    /** POST /api/v1/tenant/ess/profile-change-requests/{id}/cancel — withdraw a pending request. */
    @PostMapping("/profile-change-requests/{id}/cancel")
    public ApiResponse<ProfileChangeRequestDTO> cancelProfileChangeRequest(@PathVariable String id) {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(profileChangeRequestService.cancelOwn(actorContextResolver.resolve(), id));
    }
}
