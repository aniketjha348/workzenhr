package com.workzenhr.modules.employees.api;
import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.EssResponse;
import com.workzenhr.modules.employees.application.EssService;
import com.workzenhr.modules.employees.application.EssTeamResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Real path from src/app/api/v1/tenant/ess/route.ts. Any tenant user with an
 * employee profile; strictly self-scoped (service uses ctx.employeeId).
 */
@RestController
@RequestMapping("/api/v1/tenant/ess")
public class EssController {

    private final EssService essService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public EssController(EssService essService, EmployeeActorContextResolver actorContextResolver, CurrentUserProvider currentUserProvider) {
        this.essService = essService;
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
}
