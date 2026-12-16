package com.workzenhr.modules.platformadmin.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.platformadmin.application.CreatePlatformUserRequestDto;
import com.workzenhr.modules.platformadmin.application.CreatePlatformUserResponseDto;
import com.workzenhr.modules.platformadmin.application.ListResponseDto;
import com.workzenhr.modules.platformadmin.application.PlatformUserDto;
import com.workzenhr.modules.platformadmin.application.PlatformUserResponseDto;
import com.workzenhr.modules.platformadmin.application.PlatformUserService;
import com.workzenhr.modules.platformadmin.application.TempPasswordDto;
import com.workzenhr.modules.platformadmin.application.UpdatePlatformUserRequestDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Port of {@code src/modules/platform-admin/api/platform/users/**} routes.
 * All endpoints require SUPER_ADMIN, enforced through
 * {@link PlatformActorResolver}: platform-user management can mint logins and
 * reset passwords, so it is never available to OPERATIONS or SUPPORT.
 */
@RestController
@RequestMapping("/api/v1/platform/users")
public class PlatformUserController {

    private final PlatformUserService platformUserService;

    public PlatformUserController(PlatformUserService platformUserService) {
        this.platformUserService = platformUserService;
    }

    @GetMapping
    public ApiResponse<ListResponseDto<PlatformUserDto>> listPlatformUsers() {
        PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN);
        return ApiResponse.ok(platformUserService.listPlatformUsers());
    }

    @PostMapping
    public ApiResponse<CreatePlatformUserResponseDto> createPlatformUser(
            HttpServletRequest request,
            @Valid @RequestBody CreatePlatformUserRequestDto body) {
        return ApiResponse.ok(platformUserService.createPlatformUser(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN), body,
                PlatformActorResolver.clientIp(request)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<PlatformUserResponseDto> updatePlatformUser(
            HttpServletRequest request,
            @PathVariable String id,
            @Valid @RequestBody UpdatePlatformUserRequestDto body) {
        return ApiResponse.ok(platformUserService.updatePlatformUser(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN), id, body,
                PlatformActorResolver.clientIp(request)));
    }

    @PostMapping("/{id}/reset-password")
    public ApiResponse<TempPasswordDto> resetPlatformUserPassword(
            HttpServletRequest request, @PathVariable String id) {
        return ApiResponse.ok(platformUserService.resetPlatformUserPassword(
                PlatformActorResolver.requirePlatformUser(PlatformActorResolver.SUPER_ADMIN), id,
                PlatformActorResolver.clientIp(request)));
    }
}
