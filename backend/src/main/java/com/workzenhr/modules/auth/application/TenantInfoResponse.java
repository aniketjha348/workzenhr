package com.workzenhr.modules.auth.application;

import java.util.Map;

/**
 * Workspace block of a tenant session payload — mirrors TS {@code TenantInfo}
 * in {@code modules/auth/types.ts}. {@code trialEndsAt} stays an ISO-8601
 * string (or {@code null}) exactly as in TS; {@code planName}/{@code planKey}
 * come from the tenant's subscription plan and {@code features}/
 * {@code maintenance} from platform settings (cross-module — see
 * docs/modules/auth.md).
 */
public record TenantInfoResponse(
        String id,
        String name,
        String slug,
        String logoText,
        String brandColor,
        String status,
        String planName,
        String planKey,
        String trialEndsAt,
        Map<String, Boolean> features,
        MaintenanceInfo maintenance
) {
}
