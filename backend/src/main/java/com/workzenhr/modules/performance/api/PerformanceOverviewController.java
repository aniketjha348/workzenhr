package com.workzenhr.modules.performance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.performance.application.OverviewActorContext;
import com.workzenhr.modules.performance.application.PerformanceOverviewDTO;
import com.workzenhr.modules.performance.application.PerformanceOverviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Port of GET /api/v1/tenant/performance/overview
 * (api/performance/overview/route.ts).
 *
 * <p>Actor context (Wave X): built exclusively from the authenticated
 * tenant session via {@link CurrentUserProvider}. Cycle-rollup visibility
 * ({@code performance:read_all} / {@code performance:manage_cycles}) is
 * decided inside the service as in TS; the TS feature gate stays with the
 * foundation layer (documented in docs/modules/performance.md).
 */
@RestController
@RequestMapping("/api/v1/tenant/performance/overview")
public class PerformanceOverviewController {

    private final PerformanceOverviewService overviewService;
    private final CurrentUserProvider currentUserProvider;

    public PerformanceOverviewController(PerformanceOverviewService overviewService,
                                         CurrentUserProvider currentUserProvider) {
        this.overviewService = overviewService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<PerformanceOverviewDTO> getOverview() {
        CurrentUser user = currentUserProvider.requireTenantUser();
        OverviewActorContext ctx = new OverviewActorContext(
                user.tenantId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : List.copyOf(user.permissions()));
        return ApiResponse.ok(overviewService.getPerformanceOverview(ctx));
    }
}
