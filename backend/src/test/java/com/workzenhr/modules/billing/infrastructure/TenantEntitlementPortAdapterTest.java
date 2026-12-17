package com.workzenhr.modules.billing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.application.ModuleCatalogServiceImpl;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TenantEntitlementPortAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private SubscriptionSnapshotRepository snapshotRepository;
    private TenantEntitlementPortAdapter adapter;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        planRepository = mock(PlanRepository.class);
        snapshotRepository = mock(SubscriptionSnapshotRepository.class);
        adapter = new TenantEntitlementPortAdapter(subscriptionRepository, planRepository,
                new ModuleCatalogServiceImpl(), snapshotRepository);
    }

    @Test
    void activeTrialCanUseAPlanIncludedModule() {
        Plan plan = plan("[\"attendance\"]");
        Subscription subscription = subscription("TRIAL",
                NOW.plusSeconds(3600), NOW.plusSeconds(86400));
        when(subscriptionRepository.findByTenantId("t1")).thenReturn(Optional.of(subscription));
        when(planRepository.findById("p1")).thenReturn(Optional.of(plan));
        when(snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc("t1")).thenReturn(Optional.empty());

        assertThat(adapter.isModuleEntitled("t1", "attendance", NOW)).isTrue();
        assertThat(adapter.isModuleEntitled("t1", "payroll", NOW)).isFalse();
    }

    @Test
    void expiredTrialAndExpiredActivePeriodFailClosed() {
        Plan plan = plan("[\"attendance\"]");
        when(planRepository.findById("p1")).thenReturn(Optional.of(plan));
        when(snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc("t1")).thenReturn(Optional.empty());

        when(subscriptionRepository.findByTenantId("t1")).thenReturn(Optional.of(
                subscription("TRIAL", NOW.minusSeconds(1), NOW.plusSeconds(86400))));
        assertThat(adapter.isModuleEntitled("t1", "attendance", NOW)).isFalse();

        when(subscriptionRepository.findByTenantId("t1")).thenReturn(Optional.of(
                subscription("ACTIVE", NOW.plusSeconds(3600), NOW.minusSeconds(1))));
        assertThat(adapter.isModuleEntitled("t1", "attendance", NOW)).isFalse();
    }

    @Test
    void cancelledSubscriptionRetainsAccessOnlyUntilPaidPeriodEnds() {
        Plan plan = plan("[\"attendance\"]");
        when(planRepository.findById("p1")).thenReturn(Optional.of(plan));
        when(snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc("t1")).thenReturn(Optional.empty());
        when(subscriptionRepository.findByTenantId("t1")).thenReturn(Optional.of(
                subscription("CANCELLED", NOW.minusSeconds(3600), NOW.plusSeconds(3600))));

        assertThat(adapter.isModuleEntitled("t1", "attendance", NOW)).isTrue();
        assertThat(adapter.isModuleEntitled("t1", "attendance", NOW.plusSeconds(3601))).isFalse();
    }

    @Test
    void latestSubscriptionSnapshotOverridesMutablePlanModules() {
        Plan plan = plan("[\"attendance\"]");
        SubscriptionSnapshot snapshot = new SubscriptionSnapshot();
        snapshot.setTenantId("t1");
        snapshot.setModules("[\"leave\"]");
        when(subscriptionRepository.findByTenantId("t1")).thenReturn(Optional.of(
                subscription("ACTIVE", NOW.plusSeconds(3600), NOW.plusSeconds(86400))));
        when(planRepository.findById("p1")).thenReturn(Optional.of(plan));
        when(snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc("t1"))
                .thenReturn(Optional.of(snapshot));

        assertThat(adapter.isModuleEntitled("t1", "attendance", NOW)).isFalse();
        assertThat(adapter.isModuleEntitled("t1", "leave", NOW)).isTrue();
        assertThat(adapter.planModules("t1")).contains("leave").doesNotContain("attendance");
    }

    @Test
    void expiredTrialSessionPayloadHidesGatedModules() {
        Plan plan = plan("[\"attendance\"]");
        when(subscriptionRepository.findByTenantId("t1")).thenReturn(Optional.of(
                subscription("TRIAL", Instant.now().minusSeconds(1), Instant.now().plusSeconds(86400))));
        when(planRepository.findById("p1")).thenReturn(Optional.of(plan));
        when(snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc("t1")).thenReturn(Optional.empty());

        assertThat(adapter.planModules("t1")).contains("employees").doesNotContain("attendance");
    }

    @Test
    void missingSubscriptionOrUnknownStatusFailsClosed() {
        when(subscriptionRepository.findByTenantId("missing")).thenReturn(Optional.empty());
        assertThat(adapter.isModuleEntitled("missing", "attendance", NOW)).isFalse();

        when(subscriptionRepository.findByTenantId("t1")).thenReturn(Optional.of(
                subscription("PAST_DUE", NOW.plusSeconds(3600), NOW.plusSeconds(86400))));
        assertThat(adapter.isModuleEntitled("t1", "attendance", NOW)).isFalse();
    }

    private static Plan plan(String modules) {
        Plan plan = new Plan();
        plan.setId("p1");
        plan.setKey("custom");
        plan.setModules(modules);
        return plan;
    }

    private static Subscription subscription(String status, Instant trialEnd, Instant periodEnd) {
        Subscription subscription = new Subscription();
        subscription.setTenantId("t1");
        subscription.setPlanId("p1");
        subscription.setStatus(status);
        subscription.setTrialEndsAt(trialEnd);
        subscription.setCurrentPeriodEnd(periodEnd);
        return subscription;
    }
}
