package com.workzenhr.modules.billing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.application.ModuleCatalogServiceImpl;
import com.workzenhr.modules.billing.application.SubscriptionPolicyServiceImpl;
import com.workzenhr.platform.tenant.PlatformSettingsData;
import com.workzenhr.platform.tenant.PlatformSettingsPort;
import com.workzenhr.platform.tenant.TenantApiEntitlementPort;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import com.workzenhr.platform.tenant.TenantFeatureOverridePort;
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
    private TenantFeatureOverridePort featureOverrides;
    private TenantApiEntitlementPortAdapter adapter;

    @BeforeEach
    void setUp() {
        entitlements = mock(TenantEntitlementPort.class);
        platformSettings = mock(PlatformSettingsPort.class);
        featureOverrides = mock(TenantFeatureOverridePort.class);
        adapter = new TenantApiEntitlementPortAdapter(
                entitlements,
                new ModuleCatalogServiceImpl(),
                new SubscriptionPolicyServiceImpl(),
                platformSettings,
                Clock.fixed(NOW, ZoneOffset.UTC));
        adapter.setTenantFeatureOverridePort(featureOverrides);
        when(platformSettings.currentSettings()).thenReturn(Optional.empty());
        when(featureOverrides.overrides(TENANT)).thenReturn(Map.of());
    }

    private static TenantEntitlementPort.Entitlement entitlement(
            String status, Instant periodEnd, Instant cancelledAt) {
        return new TenantEntitlementPort.Entitlement(
                "sub-1", "plan-1", "Starter", "starter", status, "MONTHLY", 10,
                NOW.minusSeconds(30 * 86_400L), NOW.plusSeconds(7 * 86_400L),
                periodEnd, cancelledAt);
    }

    private static void assertDenialCode(Optional<TenantApiEntitlementPort.Denial> denial,
                                         String expectedCode) {
        assertThat(denial)
                .get()
                .extracting(TenantApiEntitlementPort.Denial::code)
                .isEqualTo(expectedCode);
    }

    @Test
    void billingPathsStayReachableWhenTheSubscriptionHasExpired() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.minusSeconds(60 * 86_400L), null)));

        // Billing is the recovery surface: exempt from the access denial only.
        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/billing")).isEmpty();
        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/billing/summary")).isEmpty();
        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/billing/invoices")).isEmpty();

        // Every other tenant API keeps the denial.
        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register"),
                "SUBSCRIPTION_ACCESS_DENIED");
    }

    @Test
    void billingExemptionIsSegmentBoundedAndStillNeedsATenant() {
        assertDenialCode(adapter.denialFor(null, "/api/v1/tenant/billing/summary"),
                "TENANT_NOT_RESOLVED");

        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.minusSeconds(60 * 86_400L), null)));
        // A lookalike prefix is not the billing surface.
        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/billing-extra"),
                "SUBSCRIPTION_ACCESS_DENIED");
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

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs"),
                "FEATURE_NOT_ENTITLED");
    }

    @Test
    void deniesFeatureModuleExplicitlyDisabledByPlatformFeatureSwitch() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance", "leave"));
        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(Map.of("attendance", false), false, null)));

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register"),
                "FEATURE_DISABLED");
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

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs"),
                "FEATURE_NOT_ENTITLED");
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

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/employees"),
                "SUBSCRIPTION_ACCESS_DENIED");

        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement(
                        "CANCELLED", NOW.plusSeconds(30 * 86_400L), NOW.minusSeconds(1))));

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/employees"),
                "SUBSCRIPTION_ACCESS_DENIED");
    }

    @Test
    void expiredStatusIsDenied() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement(
                        "EXPIRED", NOW.plusSeconds(30 * 86_400L), null)));

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/employees"),
                "SUBSCRIPTION_ACCESS_DENIED");
    }

    @Test
    void trialSubscriptionRemainsAccessibleWithinPeriodAndGraceWindow() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("TRIAL", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("payroll"));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs")).isEmpty();

        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("TRIAL", NOW.minusSeconds(3 * 86_400L), null)));
        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs")).isEmpty();
    }

    @Test
    void trialSubscriptionPastGraceWindowIsDenied() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("TRIAL", NOW.minusSeconds(8 * 86_400L), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("payroll"));

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs"),
                "SUBSCRIPTION_ACCESS_DENIED");
    }

    @Test
    void planDowngradeRevokesRemovedModulesButKeepsRemainingOnes() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT))
                .thenReturn(List.of("attendance", "leave", "payroll"))
                .thenReturn(List.of("attendance", "leave"));

        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs")).isEmpty();
        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/payroll/runs"),
                "FEATURE_NOT_ENTITLED");
        assertThat(adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register")).isEmpty();
    }

    @Test
    void rejectsMissingTenantIdentity() {
        assertDenialCode(adapter.denialFor(" ", "/api/v1/tenant/payroll/runs"),
                "TENANT_NOT_RESOLVED");
        assertDenialCode(adapter.denialForModule(null, "payroll"), "TENANT_NOT_RESOLVED");
    }

    @Test
    void moduleCheckAllowsEntitledFeatureModule() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance", "documents"));

        assertThat(adapter.denialForModule(TENANT, "documents")).isEmpty();
    }

    @Test
    void moduleCheckDeniesFeatureModuleMissingFromPlan() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance", "leave"));

        assertDenialCode(adapter.denialForModule(TENANT, "recruitment"),
                "FEATURE_NOT_ENTITLED");
    }

    @Test
    void moduleCheckDeniesFeatureModuleDisabledByPlatformSwitch() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));
        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(Map.of("documents", false), false, null)));

        assertDenialCode(adapter.denialForModule(TENANT, "documents"), "FEATURE_DISABLED");
    }

    @Test
    void moduleCheckAllowsAlwaysOnModuleWithoutPlanListEntry() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance"));

        assertThat(adapter.denialForModule(TENANT, "employees")).isEmpty();
        verify(entitlements, never()).planModules(TENANT);
    }

    @Test
    void moduleCheckMissingSubscriptionDeniesFeatureModuleButAllowsAlwaysOnModule() {
        when(entitlements.findByTenantId(TENANT)).thenReturn(Optional.empty());

        assertDenialCode(adapter.denialForModule(TENANT, "documents"), "FEATURE_NOT_ENTITLED");
        assertThat(adapter.denialForModule(TENANT, "employees")).isEmpty();
    }

    @Test
    void moduleCheckRejectsBlankAndUnknownModuleKeys() {
        assertDenialCode(adapter.denialForModule(TENANT, " "), "MODULE_NOT_RESOLVED");
        assertDenialCode(adapter.denialForModule(TENANT, "not-a-module"), "UNKNOWN_MODULE");
    }

    @Test
    void unavailablePlatformSettingsLeaveFeatureModuleAllowed() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));

        assertThat(adapter.denialForModule(TENANT, "documents")).isEmpty();
    }

    @Test
    void nullFeatureMapAndUnrelatedSwitchesDoNotDisableModule() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));
        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(null, false, null)));
        assertThat(adapter.denialForModule(TENANT, "documents")).isEmpty();

        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(Map.of("attendance", false), false, null)));
        assertThat(adapter.denialForModule(TENANT, "documents")).isEmpty();
    }

    @Test
    void platformSettingsFailurePropagatesSoBoundaryCanFailClosed() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));
        IllegalStateException failure = new IllegalStateException("settings store unavailable");
        when(platformSettings.currentSettings()).thenThrow(failure);

        assertThatThrownBy(() -> adapter.denialForModule(TENANT, "documents"))
                .isSameAs(failure);
    }

    @Test
    void entitlementLookupFailurePropagatesSoBoundaryCanFailClosed() {
        IllegalStateException failure = new IllegalStateException("billing store unavailable");
        when(entitlements.findByTenantId(TENANT)).thenThrow(failure);

        assertThatThrownBy(() -> adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register"))
                .isSameAs(failure);
        assertThatThrownBy(() -> adapter.denialForModule(TENANT, "documents"))
                .isSameAs(failure);
    }

    // ------------------------------------- per-tenant feature overrides (SEC-02)

    @Test
    void tenantFeatureOverrideDisablesModuleEvenWhenGlobalSwitchIsOn() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("attendance"));
        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(Map.of("attendance", true), false, null)));
        when(featureOverrides.overrides(TENANT)).thenReturn(Map.of("attendance", false));

        assertDenialCode(adapter.denialFor(TENANT, "/api/v1/tenant/attendance/register"),
                "FEATURE_DISABLED");
        assertDenialCode(adapter.denialForModule(TENANT, "attendance"), "FEATURE_DISABLED");
    }

    @Test
    void tenantFeatureOverrideCannotReEnablePlatformDisabledModule() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));
        when(platformSettings.currentSettings()).thenReturn(Optional.of(
                new PlatformSettingsData(Map.of("documents", false), false, null)));
        when(featureOverrides.overrides(TENANT)).thenReturn(Map.of("documents", true));

        assertDenialCode(adapter.denialForModule(TENANT, "documents"), "FEATURE_DISABLED");
    }

    @Test
    void tenantFeatureOverrideTrueAllowsModuleWhenGlobalSwitchIsAbsent() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));
        when(featureOverrides.overrides(TENANT)).thenReturn(Map.of("documents", true));

        assertThat(adapter.denialForModule(TENANT, "documents")).isEmpty();
    }

    @Test
    void tenantFeatureOverrideForAnotherFlagDoesNotAffectModule() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));
        when(featureOverrides.overrides(TENANT)).thenReturn(Map.of("attendance", false));

        assertThat(adapter.denialForModule(TENANT, "documents")).isEmpty();
    }

    @Test
    void tenantFeatureOverrideLookupFailurePropagatesForFailClosedBoundary() {
        when(entitlements.findByTenantId(TENANT))
                .thenReturn(Optional.of(entitlement("ACTIVE", NOW.plusSeconds(86_400), null)));
        when(entitlements.planModules(TENANT)).thenReturn(List.of("documents"));
        IllegalStateException failure = new IllegalStateException("tenant override store unavailable");
        when(featureOverrides.overrides(TENANT)).thenThrow(failure);

        assertThatThrownBy(() -> adapter.denialForModule(TENANT, "documents"))
                .isSameAs(failure);
    }
}
