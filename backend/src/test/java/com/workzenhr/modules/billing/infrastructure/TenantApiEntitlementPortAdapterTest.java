package com.workzenhr.modules.billing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.application.ModuleCatalogServiceImpl;
import com.workzenhr.modules.billing.application.SubscriptionPolicyServiceImpl;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TenantApiEntitlementPortAdapterTest {

    private static final String TENANT = "tenant-a";
    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

    private TenantEntitlementPort entitlements;
    private PlatformSettingsPort platformSettings;
    private TenantApiEntitlementPortAdapter adapter;

    @BeforeEach
    void setUp() {
        entitlements = mock(TenantEntitlementPort.class);
        platformSettings = mock(PlatformSettingsPort.class);
        adapter = new TenantApiEntitlementPortAdapter(
                entitlements,
                new ModuleCatalogServiceImpl(),
                new SubscriptionPolicyServiceImpl(),
                platformSettings,
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(platformSettings.currentSettings()).thenReturn(Optional.empty());
    }

    private static TenantEntitlementPort.Entitlement entitlement(
            String status, Instant periodEnd, Instant cancelledAt) {
        return new TenantEntitlementPort.Entitlement(
                "sub-1", "plan-1", "Starter", "starter", status, "MONTHLY", 10,
                NOW.minusSeconds(30 * 86_400L), NOW.plusSeconds(7 * 86_400L),
                periodEnd, cancelledAt);
    }

    @Test
    void allowsFeatureModuleIncludedInCurrentPlan() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("TRIAL", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance", "leave"));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register")).isEmpty();
    }

    @Test
    void deniesFeatureModuleMissingFromPlan() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance", "leave"));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs"))
                .get()
                .extracting(TenantApiEntitlementPort.Denial::code)
                .isEqualTo("FEATURE_NOT_ENTITLED");
    }

    @Test
    void deniesFeatureModuleExplicitlyDisabledByPlatformFeatureSwitch() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance", "leave"));
        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(Map.of("attendance", false), false, null)));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register"))
                .get()
                .extracting(TenantApiEntitlementPort.Denial::code)
                .isEqualTo("FEATURE_DISABLED");
    }

    @Test
    void allowsFeatureModuleWhenPlatformFeatureSwitchIsEnabled() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance", "leave"));
        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(Map.of("attendance", true), false, null)));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register")).isEmpty();
    }

    @Test
    void missingSubscriptionDoesNotGrantFeatureGatedModules() {
        when(entitlements.findByTenantId(TENANT)).thenReturn(Optional.empty());

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs"))
                .get()
                .extracting(TenantApiEntitlementPort.Denial::code)
                .isEqualTo("FEATURE_NOT_ENTITLED");
    }

    @Test
    void alwaysOnModulesAreNotPlanGated() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/employees")).isEmpty();
    }

    @Test
    void expiredAndCancelledSubscriptionsAreDeniedEvenOnAlwaysOnModules() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement(
                        "ACTIVE", NOW.minusSeconds(8 * 86_400L), null)));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/employees"))
                .get()
                .extracting(TenantApiEntitlementPort.Denial::code)
                .isEqualTo("SUBSCRIPTION_ACCESS_DENIED");

        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement(
                        "CANCELLED", NOW.plusSeconds(30 * 86_400L), NOW.minusSeconds(1))));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/employees"))
                .get()
                .extracting(TenantApiEntitlementPort.Denial::code)
                .isEqualTo("SUBSCRIPTION_ACCESS_DENIED");
    }

    @Test
    void rejectsMissingTenantIdentity() {
        assertThat(adapter.denialFor(" ", "/api/v1/tenant/payroll/runs"))
                .get()
                .extracting(TenantApiEntitlementPort.Denial::code)
                .isEqualTo("TENANT_NOT_RESOLVED");
    }
}
