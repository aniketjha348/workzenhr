package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.PlatformSettingsResponseDto;
import com.workzenhr.modules.platformadmin.application.PlatformSettingsService;
import com.workzenhr.modules.platformadmin.application.UpdatePlatformSettingsRequestDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of {@code /api/v1/platform/settings}: read SUPPORT+, patch SUPER_ADMIN.
 * The hostname validation on {@code baseDomain} is load-bearing (see patch DTO).
 */
@RestController
@RequestMapping("/api/v1/platform/settings")
public class PlatformSettingsController {

    private final PlatformSettingsService platformSettingsService;

    public PlatformSettingsController(PlatformSettingsService platformSettingsService) {
        this.platformSettingsService = platformSettingsService;
    }

    @GetMapping
    public ApiResponse<PlatformSettingsResponseDto> getPlatformSettings() {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPPORT);
        return ApiResponse.ok(platformSettingsService.getPlatformSettings());
    }

    @PatchMapping
    public ApiResponse<PlatformSettingsResponseDto> updatePlatformSettings(
            HttpServletRequest request,
            @Valid @RequestBody UpdatePlatformSettingsRequestDto body) {
        return ApiResponse.ok(platformSettingsService.updatePlatformSettings(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN),
                body.settings(), PlatformActorResolver.clientIp(request)));
    }
}
