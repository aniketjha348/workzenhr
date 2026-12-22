package com.workzenhr.modules.employees.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.EmployeeAvatarDto;
import com.workzenhr.modules.employees.application.EmployeeAvatarService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Self-profile and HR-managed employee photo endpoints:
 * <ul>
 *   <li>{@code /api/v1/tenant/employees/me/avatar} — current user's own photo (any authenticated tenant user).</li>
 *   <li>{@code /api/v1/tenant/employees/{employeeId}/avatar} — HR read/write gated by employees:read / employees:write.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/tenant/employees")
public class EmployeeAvatarController {

    private final EmployeeAvatarService avatarService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeAvatarController(EmployeeAvatarService avatarService,
                                    EmployeeActorContextResolver actorContextResolver,
                                    CurrentUserProvider currentUserProvider) {
        this.avatarService = avatarService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/me/avatar/meta")
    public ApiResponse<EmployeeAvatarDto> myAvatarMeta() {
        currentUserProvider.requireTenantUser();
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(avatarService.getMeta(ctx, ctx.employeeId(), true));
    }

    @GetMapping("/me/avatar")
    public ResponseEntity<byte[]> readMyAvatar() {
        currentUserProvider.requireTenantUser();
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return binaryResponse(avatarService.read(ctx, ctx.employeeId()));
    }

    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<EmployeeAvatarDto> uploadMyAvatar(@RequestParam("file") MultipartFile file) {
        currentUserProvider.requireTenantUser();
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(avatarService.upload(
                ctx, ctx.employeeId(), readBytes(file), file.getContentType(), file.getOriginalFilename(), true));
    }

    @DeleteMapping("/me/avatar")
    public ApiResponse<EmployeeAvatarDto> deleteMyAvatar() {
        currentUserProvider.requireTenantUser();
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(avatarService.delete(ctx, ctx.employeeId(), true));
    }

    @GetMapping("/{employeeId}/avatar/meta")
    public ApiResponse<EmployeeAvatarDto> employeeAvatarMeta(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser("employees:read");
        return ApiResponse.ok(avatarService.getMeta(actorContextResolver.resolve(), employeeId, false));
    }

    @GetMapping("/{employeeId}/avatar")
    public ResponseEntity<byte[]> readEmployeeAvatar(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser("employees:read");
        return binaryResponse(avatarService.read(actorContextResolver.resolve(), employeeId));
    }

    @PostMapping(value = "/{employeeId}/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<EmployeeAvatarDto> uploadEmployeeAvatar(
            @PathVariable String employeeId, @RequestParam("file") MultipartFile file) {
        currentUserProvider.requireTenantUser("employees:write");
        return ApiResponse.ok(avatarService.upload(
                actorContextResolver.resolve(), employeeId, readBytes(file),
                file.getContentType(), file.getOriginalFilename(), false));
    }

    @DeleteMapping("/{employeeId}/avatar")
    public ApiResponse<EmployeeAvatarDto> deleteEmployeeAvatar(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser("employees:write");
        return ApiResponse.ok(avatarService.delete(actorContextResolver.resolve(), employeeId, false));
    }

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new BusinessException("Could not read uploaded image.");
        }
    }

    private static ResponseEntity<byte[]> binaryResponse(EmployeeAvatarService.AvatarBinary binary) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(binary.contentType()))
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(binary.bytes());
    }
}
