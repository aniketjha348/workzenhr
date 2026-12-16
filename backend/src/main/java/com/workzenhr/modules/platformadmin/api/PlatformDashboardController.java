package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.DashboardDto;
import com.workzenhr.modules.platformadmin.application.DashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Port of {@code GET /api/v1/platform/dashboard} (SUPPORT+). */
@RestController
@RequestMapping("/api/v1/platform/dashboard")
public class PlatformDashboardController {

    private final DashboardService dashboardService;

    public PlatformDashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    public ApiResponse<DashboardDto> getDashboard() {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(dashboardService.getDashboard());
    }
}
