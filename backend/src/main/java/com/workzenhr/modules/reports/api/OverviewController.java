package com.workzenhr.modules.reports.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.reports.application.OverviewDto;
import com.workzenhr.modules.reports.application.OverviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/v1/tenant/overview} — tenant dashboard payload.
 * TS source: {@code D:\hrms\src\modules\reports\api\overview\route.ts}
 * (via stub {@code src/app/api/v1/tenant/overview/route.ts}); perm {@code employees:read}.
 *
 * <p>Wave X: the {@code employees:read} gate is now enforced from the
 * authenticated session. Inside the service, privileged sections
 * ({@code pendingLeaveRequests} needs {@code leave:read_all},
 * {@code recentActivities} needs {@code audit:read}) are omitted without
 * the matching permission, and "today" follows the tenant timezone.
 */
@RestController
@RequestMapping("/api/v1/tenant/overview")
public class OverviewController {

    private static final String PERMISSION_READ = "employees:read";

    private final OverviewService overviewService;
    private final CurrentUserProvider currentUserProvider;

    public OverviewController(OverviewService overviewService,
                              CurrentUserProvider currentUserProvider) {
        this.overviewService = overviewService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<OverviewDto> getOverview() {
        currentUserProvider.requireTenantUser(PERMISSION_READ);
        return ApiResponse.ok(overviewService.getOverview());
    }
}
