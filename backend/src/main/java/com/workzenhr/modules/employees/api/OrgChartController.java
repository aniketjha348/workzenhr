package com.workzenhr.modules.employees.api;
import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.OrgChartResponse;
import com.workzenhr.modules.employees.application.OrgChartService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Real path from src/app/api/v1/tenant/org-chart/route.ts (perm org:read). */
@RestController
@RequestMapping("/api/v1/tenant/org-chart")
public class OrgChartController {
    private static final String READ = "org:read";


    private final OrgChartService orgChartService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public OrgChartController(OrgChartService orgChartService,
                              EmployeeActorContextResolver actorContextResolver,
                              CurrentUserProvider currentUserProvider) {
        this.orgChartService = orgChartService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/org-chart — reporting graph. */
    @GetMapping
    public ApiResponse<OrgChartResponse> getOrgChart() {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(orgChartService.getOrgChart(ctx));
    }
}
