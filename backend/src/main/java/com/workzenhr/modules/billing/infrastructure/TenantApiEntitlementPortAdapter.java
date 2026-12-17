package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.application.ModuleCatalogService;
import com.workzenhr.modules.billing.application.SubscriptionAccessDTO;
import com.workzenhr.modules.billing.application.SubscriptionAccessInputDTO;
import com.workzenhr.modules.billing.application.SubscriptionPolicyService;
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
 * catalog's existing list of feature-gated modules. Always-on modules remain
 * available. A missing subscription does not lock core workspace APIs, but
 * it does not grant any of the feature-gated modules either.
 */
@Component
public class TenantApiEntitlementPortAdapter implements TenantApiEntitlementPort {

    private final TenantEntitlementPort entitlementPort;
    private final ModuleCatalogService moduleCatalog;
    private final SubscriptionPolicyService subscriptionPolicy;
    private final Clock clock;

    @Autowired
    public TenantApiEntitlementPortAdapter(
            TenantEntitlementPort entitlementPort,
            ModuleCatalogService moduleCatalog,
            SubscriptionPolicyService subscriptionPolicy) {
        this(entitlementPort, moduleCatalog, subscriptionPolicy, Clock.systemUTC());
    }

    TenantApiEntitlementPortAdapter(
            TenantEntitlementPort entitlementPort,
            ModuleCatalogService moduleCatalog,
            SubscriptionPolicyService subscriptionPolicy,
            Clock clock) {
        this.entitlementPort = entitlementPort;
        this.moduleCatalog = moduleCatalog;
        this.subscriptionPolicy = subscriptionPolicy;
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

        List<String> entitledModules = entitlement.isEmpty()
                ? List.of()
                : entitlementPort.planModules(tenantId);
        String requiredModule = gatedModule.get();
        if (!entitledModules.contains(requiredModule)) {
            return Optional.of(new Denial(
                    "FEATURE_NOT_ENTITLED",
                    "This workspace plan does not include the requested module."));
        }

        return Optional.empty();
    }
}
