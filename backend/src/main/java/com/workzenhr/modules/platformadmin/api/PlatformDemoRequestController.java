package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.DemoRequestPatchDto;
import com.workzenhr.modules.platformadmin.application.DemoRequestResponseDto;
import com.workzenhr.modules.platformadmin.application.DemoRequestService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Port of {@code PATCH /api/v1/platform/demo-requests/{id}} (OPERATIONS+). */
@RestController
@RequestMapping("/api/v1/platform/demo-requests")
public class PlatformDemoRequestController {

    private final DemoRequestService demoRequestService;

    public PlatformDemoRequestController(DemoRequestService demoRequestService) {
        this.demoRequestService = demoRequestService;
    }

    @PatchMapping("/{id}")
    public ApiResponse<DemoRequestResponseDto> updateDemoRequest(
            HttpServletRequest request,
            @PathVariable String id,
            @Valid @RequestBody DemoRequestPatchDto body) {
        return ApiResponse.ok(demoRequestService.updateDemoRequest(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.OPERATIONS), id, body,
                PlatformActorResolver.clientIp(request)));
    }
}
