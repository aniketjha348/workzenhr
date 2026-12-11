package com.workzenhr.modules.auth.application;

import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Builds the tenant workspace block of a session payload (name, slug, branding,
 * status, plan, platform feature flags, maintenance banner) plus the plan's
 * entitled module keys — replacing the former
 * {@code SessionPayloads.tenantInfo} stub that always returned nulls, and the
 * hardcoded empty {@code planModules} list in the login/me flows.
 *
 * <p>Auth never imports the billing/platformadmin business modules: it reads
 * through the tenant foundation ports ({@link TenantDirectoryPort},
 * {@link TenantEntitlementPort}, {@link PlatformSettingsPort}), whose adapters
 * live in those modules.
 *
 * <p>Fail-open by design: a missing tenant row, subscription or settings row
 * degrades to null fields / an empty module list, so a login never fails
 * because a projection is incomplete.
 */
@Service
public class TenantSessionInfoService {

    private final TenantDirectoryPort tenantDirectoryPort;
    private final TenantEntitlementPort tenantEntitlementPort;
    private final PlatformSettingsPort platformSettingsPort;

    public TenantSessionInfoService(TenantDirectoryPort tenantDirectoryPort,
                                    TenantEntitlementPort tenantEntitlementPort,
                                    PlatformSettingsPort platformSettingsPort) {
        this.tenantDirectoryPort = tenantDirectoryPort;
        this.tenantEntitlementPort = tenantEntitlementPort;
        this.platformSettingsPort = platformSettingsPort;
    }

    /**
     * Resolves the workspace shown on the tenant login page (name, logo text,
     * brand colour) from the subdomain slug. Suspended/deleted workspaces are
     * reported as not found so the login page never reveals them.
     */
    @Transactional(readOnly = true)
    public Optional<WorkspaceResponse> resolveWorkspace(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        return tenantDirectoryPort.findBySlug(slug.trim())
                .filter(entry -> entry.status() != null)
                .filter(entry -> "ACTIVE".equalsIgnoreCase(entry.status())
                        || "TRIAL".equalsIgnoreCase(entry.status()))
                .map(entry -> new WorkspaceResponse(entry.name(), entry.logoText(), entry.brandColor()));
    }

    @Transactional(readOnly = true)
    public TenantSessionInfo forTenant(String tenantId) {
        Optional<TenantDirectoryEntry> tenant = tenantId == null || tenantId.isBlank()
                ? Optional.empty()
                : tenantDirectoryPort.findById(tenantId);
        Optional<TenantEntitlementPort.Entitlement> entitlement =
                tenantId == null || tenantId.isBlank()
                        ? Optional.empty()
                        : tenantEntitlementPort.findByTenantId(tenantId);
        Optional<PlatformSettingsData> settings = platformSettingsPort.currentSettings();

        Map<String, Boolean> features = settings.map(PlatformSettingsData::features).orElse(Map.of());
        MaintenanceInfo maintenance = settings
                .filter(data -> Boolean.TRUE.equals(data.maintenanceEnabled()))
                .map(data -> new MaintenanceInfo(true, data.maintenanceMessage()))
                .orElse(null);

        TenantInfoResponse info = new TenantInfoResponse(
                tenantId,
                tenant.map(TenantDirectoryEntry::name).orElse(null),
                tenant.map(TenantDirectoryEntry::slug).orElse(null),
                tenant.map(TenantDirectoryEntry::logoText).orElse(null),
                tenant.map(TenantDirectoryEntry::brandColor).orElse(null),
                tenant.map(TenantDirectoryEntry::status).orElse(null),
                entitlement.map(TenantEntitlementPort.Entitlement::planName).orElse(null),
                entitlement.map(TenantEntitlementPort.Entitlement::planKey).orElse(null),
                entitlement.map(TenantEntitlementPort.Entitlement::trialEndsAt)
                        .map(java.time.Instant::toString).orElse(null),
                features,
                maintenance);

        List<String> planModules = tenantId == null || tenantId.isBlank()
                ? List.of()
                : tenantEntitlementPort.planModules(tenantId);

        return new TenantSessionInfo(info, planModules);
    }
}
