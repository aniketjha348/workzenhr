package com.workzenhr.modules.billing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.application.ModuleCatalogServiceImpl;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Provisioning policy: Starter (any zero-priced plan) opens as a perpetual
 * ACTIVE workspace with no trial; paid plans keep the 14-day trial flow.
 */
class TenantEntitlementPortAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");

    private SubscriptionRepository subscriptions;
    private PlanRepository plans;
    private SubscriptionSnapshotRepository snapshots;
    private TenantEntitlementPortAdapter adapter;

    @BeforeEach
    void setUp() {
        subscriptions = mock(SubscriptionRepository.class);
        plans = mock(PlanRepository.class);
        snapshots = mock(SubscriptionSnapshotRepository.class);
        adapter = new TenantEntitlementPortAdapter(
                subscriptions, plans, snapshots, new ModuleCatalogServiceImpl());
        when(subscriptions.findByTenantId("tenant-a")).thenReturn(Optional.empty());
        when(subscriptions.save(any(Subscription.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static Plan plan(String key, int perSeatMonthlyPaise, int priceMonthly,
                             int includedSeats, int maxSeats) {
        Plan plan = new Plan();
        plan.setId("plan-" + key);
        plan.setKey(key);
        plan.setName(key);
        plan.setPerSeatMonthlyPaise(perSeatMonthlyPaise);
        plan.setPriceMonthly(priceMonthly);
        plan.setIncludedSeats(includedSeats);
        plan.setMaxSeats(maxSeats);
        plan.setActive(true);
        return plan;
    }

    @Test
    void freePlanOpensActiveWithoutTrial() {
        when(plans.findByKey("starter"))
                .thenReturn(Optional.of(plan("starter", 0, 0, 10, 10)));

        TenantEntitlementPort.Entitlement entitlement =
                adapter.provisionTrial("tenant-a", "starter", NOW).orElseThrow();

        assertThat(entitlement.status()).isEqualTo("ACTIVE");
        assertThat(entitlement.trialEndsAt()).isNull();
        assertThat(entitlement.seats()).isEqualTo(10);
        assertThat(entitlement.currentPeriodEnd()).isAfter(NOW.plus(3000, ChronoUnit.DAYS));
    }

    @Test
    void paidPlanKeepsTheTrialWindow() {
        when(plans.findByKey("professional"))
                .thenReturn(Optional.of(plan("professional", 14900, 149, 0, 100)));

        TenantEntitlementPort.Entitlement entitlement =
                adapter.provisionTrial("tenant-a", "professional", NOW).orElseThrow();

        assertThat(entitlement.status()).isEqualTo("TRIAL");
        assertThat(entitlement.trialEndsAt()).isEqualTo(NOW.plus(14, ChronoUnit.DAYS));
        assertThat(entitlement.currentPeriodEnd()).isEqualTo(NOW.plus(30, ChronoUnit.DAYS));
    }

    @Test
    void isFreePlanRequiresAnActiveZeroPricedPlan() {
        when(plans.findByKey("starter"))
                .thenReturn(Optional.of(plan("starter", 0, 0, 10, 10)));
        when(plans.findByKey("professional"))
                .thenReturn(Optional.of(plan("professional", 14900, 149, 0, 100)));
        Plan inactive = plan("legacy", 0, 0, 5, 5);
        inactive.setActive(false);
        when(plans.findByKey("legacy")).thenReturn(Optional.of(inactive));

        assertThat(adapter.isFreePlan("starter")).isTrue();
        assertThat(adapter.isFreePlan(" Starter ")).isTrue();
        assertThat(adapter.isFreePlan("professional")).isFalse();
        assertThat(adapter.isFreePlan("legacy")).isFalse();
        assertThat(adapter.isFreePlan("missing")).isFalse();
        assertThat(adapter.isFreePlan(" ")).isFalse();
    }
}
