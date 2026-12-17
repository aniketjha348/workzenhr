package com.workzenhr.modules.billing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.application.ModuleCatalogServiceImpl;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TenantEntitlementPortAdapterSnapshotTest {

    @Test
    void latestSubscriptionSnapshotWinsOverLaterPlanEdits() {
        SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
        PlanRepository plans = mock(PlanRepository.class);
        SubscriptionSnapshotRepository snapshots = mock(SubscriptionSnapshotRepository.class);

        Subscription subscription = new Subscription();
        subscription.setId("sub-1");
        subscription.setTenantId("tenant-a");
        subscription.setPlanId("plan-1");
        when(subscriptions.findByTenantId("tenant-a")).thenReturn(Optional.of(subscription));

        Plan plan = new Plan();
        plan.setId("plan-1");
        plan.setKey("starter");
        plan.setModules("[\"attendance\",\"leave\"]");
        when(plans.findById("plan-1")).thenReturn(Optional.of(plan));

        SubscriptionSnapshot snapshot = new SubscriptionSnapshot();
        snapshot.setModules("[\"payroll\"]");
        when(snapshots.findTopByTenantIdOrderByCreatedAtDesc("tenant-a"))
                .thenReturn(Optional.of(snapshot));

        TenantEntitlementPortAdapter adapter = new TenantEntitlementPortAdapter(
                subscriptions, plans, snapshots, new ModuleCatalogServiceImpl());

        assertThat(adapter.planModules("tenant-a"))
                .contains("payroll")
                .doesNotContain("attendance", "leave");
    }

    @Test
    void fallsBackToPlanModulesWhenNoSnapshotExists() {
        SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
        PlanRepository plans = mock(PlanRepository.class);
        SubscriptionSnapshotRepository snapshots = mock(SubscriptionSnapshotRepository.class);

        Subscription subscription = new Subscription();
        subscription.setPlanId("plan-1");
        when(subscriptions.findByTenantId("tenant-a")).thenReturn(Optional.of(subscription));

        Plan plan = new Plan();
        plan.setId("plan-1");
        plan.setKey("starter");
        plan.setModules(null);
        when(plans.findById("plan-1")).thenReturn(Optional.of(plan));
        when(snapshots.findTopByTenantIdOrderByCreatedAtDesc("tenant-a"))
                .thenReturn(Optional.empty());

        TenantEntitlementPortAdapter adapter = new TenantEntitlementPortAdapter(
                subscriptions, plans, snapshots, new ModuleCatalogServiceImpl());

        assertThat(adapter.planModules("tenant-a"))
                .contains("attendance", "leave")
                .doesNotContain("payroll");
    }
}
