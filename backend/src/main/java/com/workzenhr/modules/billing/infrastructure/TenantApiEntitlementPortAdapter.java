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
import com.workzenhr.platform.tenant.TenantFeatureOverridePort;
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

    /** Tenant self-serve billing surface exempt from the subscription denial. */
    private static final String TENANT_BILLING_PREFIX = "/api/v1/tenant/billing";

    private final TenantEntitlementPort entitlementPort;
    private final ModuleCatalogService moduleCatalog;
    private final SubscriptionPolicyService subscriptionPolicy;
    private final PlatformSettingsPort platformSettingsPort;
    private final Clock clock;
    private TenantFeatureOverridePort tenantFeatureOverridePort; // optional (tests/embedding)

    /** SEC-02 per-tenant feature overrides; absent = only global switches apply. */
    @Autowired(required = false)
    public void setTenantFeatureOverridePort(TenantFeatureOverridePort tenantFeatureOverridePort) {
        this.tenantFeatureOverridePort = tenantFeatureOverridePort;
    }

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
        if (isTenantBillingPath(requestPath)) {
            // Billing is the self-serve recovery surface: it stays reachable
            // when the subscription has expired or been cancelled. Only THIS
            // denial is bypassed - auth, tenant binding, ACTIVE-tenant,
            // verification, CSRF and maintenance stay in the boundary filter.
            return Optional.empty();
        }

        Optional<String> gatedModule = moduleCatalog.gatedModuleFromPath(requestPath);
        return evaluate(tenantId, gatedModule);
    }

    /** Exact segment match: {@code /billing} and {@code /billing/**} only. */
    private static boolean isTenantBillingPath(String requestPath) {
        return requestPath != null
                && (requestPath.equals(TENANT_BILLING_PREFIX)
                        || requestPath.startsWith(TENANT_BILLING_PREFIX + "/"));
    }

    @Override
    public Optional<Denial> denialForModule(String tenantId, String moduleKey) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.of(new Denial("TENANT_NOT_RESOLVED", "A tenant is required."));
        }
        if (moduleKey == null || moduleKey.isBlank()) {
            return Optional.of(new Denial("MODULE_NOT_RESOLVED", "A module key is required."));
        }
        Optional<ModuleDefinitionDTO> definition = moduleCatalog.getModule(moduleKey);
        if (definition.isEmpty()) {
            return Optional.of(new Denial(
                    "UNKNOWN_MODULE",
                    "The requested module is not part of the workspace catalog."));
        }
        Optional<String> gatedModule = definition.get().featureFlag() == null
                ? Optional.empty()
                : Optional.of(moduleKey);
        return evaluate(tenantId, gatedModule);
    }

    private Optional<Denial> evaluate(String tenantId, Optional<String> gatedModule) {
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
            // SEC-02: per-tenant overrides only narrow the global switch - a
            // tenant override can never re-enable a platform-disabled module.
            boolean tenantDisabled = tenantFeatureOverridePort != null
                    && Boolean.FALSE.equals(
                            tenantFeatureOverridePort.overrides(tenantId).get(featureFlag));
            if (explicitlyDisabled || tenantDisabled) {
                return Optional.of(new Denial(
                        "FEATURE_DISABLED",
                        "This workspace module is temporarily disabled."));
            }
        }

        return Optional.empty();
    }
}
