package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.MonitoringDto;
import com.workzenhr.modules.platformadmin.application.MonitoringService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Port of {@code GET /api/v1/platform/monitoring} (SUPPORT+). */
@RestController
@RequestMapping("/api/v1/platform/monitoring")
public class PlatformMonitoringController {

    private final MonitoringService monitoringService;

    public PlatformMonitoringController(MonitoringService monitoringService) {
        this.monitoringService = monitoringService;
    }

    @GetMapping
    public ApiResponse<MonitoringDto> getMonitoring() {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(monitoringService.getMonitoring());
    }
}
