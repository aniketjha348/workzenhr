package com.workzenhr.modules.settings.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.settings.application.SettingsPatchRequest;
import com.workzenhr.modules.settings.application.TenantSettingsActorContext;
import com.workzenhr.modules.settings.application.TenantSettingsDto;
import com.workzenhr.modules.settings.application.TenantSettingsService;
import com.workzenhr.modules.settings.application.TenantSettingsUpdateDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/v1/tenant/settings} — port of TS
 * {@code modules/settings/api/settings/route} (GET any tenant context,
 * statutory gated to {@code settings:manage} inside the service; PATCH
 * {@code settings:manage} + maintenance gate).
 *
 * <p>The actor context is the authenticated session (master prompt §5.1/§8):
 * tenant, email, role and resolved permissions all come from the login, so the
 * statutory-response gate can no longer be bypassed with a forged
 * {@code X-Permissions} header.
 *
 * <p>Wave X maintenance gate (TS parity): PATCH is refused while platform
 * maintenance is enabled ({@link com.workzenhr.common.ErrorCodes#FORBIDDEN}
 * 403, message carries the platform maintenance text) — wildcard ({@code *})
 * holders bypass, matching TS {@code hasPerm} semantics inside the tenant
 * boundary. When the maintenance slice is unavailable the gate does not
 * block (documented legacy fallback).
 */
@RestController
@RequestMapping("/api/v1/tenant/settings")
public class TenantSettingsController {

    private static final String MANAGE = "settings:manage";

    private final TenantSettingsService tenantSettingsService;
    private final CurrentUserProvider currentUserProvider;

    public TenantSettingsController(TenantSettingsService tenantSettingsService,
                                    CurrentUserProvider currentUserProvider) {
        this.tenantSettingsService = tenantSettingsService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<TenantSettingsDto> getTenantSettings() {
        TenantSettingsActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(tenantSettingsService.getTenantSettings(ctx));
    }

    @PatchMapping
    public ApiResponse<TenantSettingsUpdateDto> updateTenantSettings(
            @RequestBody SettingsPatchRequest request) {
        CurrentUser user = currentUserProvider.requireTenantUser(MANAGE);
        requireNotInMaintenance(user);
        TenantSettingsActorContext ctx = context(user);
        return ApiResponse.ok(tenantSettingsService.updateTenantSettings(ctx, request));
    }

    /** TS maintenance gate: PATCH blocked while maintenance is on (wildcard bypass). */
    private void requireNotInMaintenance(CurrentUser user) {
        var maintenance = tenantSettingsService.currentMaintenance();
        if (maintenance == null || !maintenance.enabled()) {
            return;
        }
        boolean wildcard = user.permissions() != null && user.permissions().contains("*");
        if (!wildcard) {
            String message = maintenance.message() != null && !maintenance.message().isBlank()
                    ? maintenance.message()
                    : "Settings are temporarily unavailable during maintenance.";
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403, message);
        }
    }

    private static TenantSettingsActorContext context(CurrentUser user) {
        return new TenantSettingsActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.permissions() == null ? java.util.List.of() : user.permissions());
    }
}
