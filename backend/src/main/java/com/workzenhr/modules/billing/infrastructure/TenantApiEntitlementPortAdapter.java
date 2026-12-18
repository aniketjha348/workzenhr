package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.application.ModuleCatalogService;
import com.workzenhr.modules.billing.application.ModuleDefinitionDTO;
import com.workzenhr.modules.billing.application.SubscriptionAccessDTO;
import com.workzenhr.modules.billing.application.SubscriptionAccessInputDTO;
import com.workzenhr.modules.billing.application.SubscriptionPolicyService;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Billing-owned implementation of the central tenant API plan gate.
 *
 * <p>Uses the same seven-day subscription grace policy as billing and the
 * catalog's feature-gated modules. It also enforces the sanitized platform
 * feature switches used by tenant sessions. Always-on modules remain
 * available unless a separate subscription policy denies workspace access.
 */
@Component
public class TenantApiEntitlementPortAdapter implements TenantApiEntitlementPort {

    private final TenantEntitlementPort entitlementPort;
    private final ModuleCatalogService moduleCatalog;
    private final SubscriptionPolicyService subscriptionPolicy;
    private final PlatformSettingsPort platformSettingsPort;
    private final Clock clock;

    @Autowired
    public TenantApiEntitlementPortAdapter(
            TenantEntitlementPort entitlementPort,
            ModuleCatalogService moduleCatalog,
            SubscriptionPolicyService subscriptionPolicy,
            PlatformSettingsPort platformSettingsPort) {
        this(entitlementPort, moduleCatalog, subscriptionPolicy,
                platformSettingsPort, Clock.systemUTC());
    }

    /** Compatibility constructor for unit tests without platform settings. */
    TenantApiEntitlementPortAdapter(
            TenantEntitlementPort entitlementPort,
            ModuleCatalogService moduleCatalog,
            SubscriptionPolicyService subscriptionPolicy,
            Clock clock) {
        this(entitlementPort, moduleCatalog, subscriptionPolicy, Optional::empty, clock);
    }

    TenantApiEntitlementPortAdapter(
            TenantEntitlementPort entitlementPort,
            ModuleCatalogService moduleCatalog,
            SubscriptionPolicyService subscriptionPolicy,
            PlatformSettingsPort platformSettingsPort,
            Clock clock) {
        this.entitlementPort = entitlementPort;
        this.moduleCatalog = moduleCatalog;
        this.subscriptionPolicy = subscriptionPolicy;
        this.platformSettingsPort = platformSettingsPort;
        this.clock = clock;
    }

    @Override
    public Optional<Denial> denialFor(String tenantId, String requestPath) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.of(new Denial("TENANT_NOT_RESOLVED", "A tenant is required."));
        }

        Optional<String> gatedModule = moduleCatalog.gatedModuleFromPath(requestPath);
        Optional<TenantEntitlementPort.Entitlement> entitlement =
                entitlementPort.findByTenantId(tenantId);

        if (entitlement.isPresent()) {
            TenantEntitlementPort.Entitlement current = entitlement.get();
            SubscriptionAccessDTO access = subscriptionPolicy.subscriptionAccess(
                    new SubscriptionAccessInputDTO(
                            current.status(),
                            current.currentPeriodEnd(),
                            current.cancelledAt(),
                            Instant.now(clock)));
            if (!access.valid()) {
                return Optional.of(new Denial(
                        "SUBSCRIPTION_ACCESS_DENIED",
                        "This workspace subscription does not currently allow access."));
            }
        }

        if (gatedModule.isEmpty()) {
            return Optional.empty();
        }

        String requiredModule = gatedModule.get();
        List<String> entitledModules = entitlement.isEmpty()
                ? List.of()
                : entitlementPort.planModules(tenantId);
        if (!entitledModules.contains(requiredModule)) {
            return Optional.of(new Denial(
                    "FEATURE_NOT_ENTITLED",
                    "This workspace plan does not include the requested module."));
        }

        Optional<ModuleDefinitionDTO> definition = moduleCatalog.getModule(requiredModule);
        String featureFlag = definition.map(ModuleDefinitionDTO::featureFlag).orElse(null);
        if (featureFlag != null) {
            Optional<PlatformSettingsData> settings = platformSettingsPort.currentSettings();
            boolean explicitlyDisabled = settings
                    .map(PlatformSettingsData::features)
                    .map(features -> features != null && Boolean.FALSE.equals(features.get(featureFlag)))
                    .orElse(false);
            if (explicitlyDisabled) {
                return Optional.of(new Denial(
                        "FEATURE_DISABLED",
                        "This workspace module is temporarily disabled by the platform."));
            }
        }

        return Optional.empty();
    }
}
