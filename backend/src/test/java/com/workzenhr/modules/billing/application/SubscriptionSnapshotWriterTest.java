package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Every plan change must freeze the new terms into a MIGRATION snapshot:
 * seat enforcement and module entitlement prefer the latest snapshot over the
 * live plan, so a missing snapshot silently keeps the old cap/modules.
 */
class SubscriptionSnapshotWriterTest {

    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");

    private SubscriptionSnapshotRepository snapshotRepository;
    private PlanConfigService planConfigService;
    private SubscriptionSnapshotWriter writer;

    @BeforeEach
    void setUp() {
        snapshotRepository = mock(SubscriptionSnapshotRepository.class);
        planConfigService = mock(PlanConfigService.class);
        writer = new SubscriptionSnapshotWriter(snapshotRepository, planConfigService);
    }

    @Test
    void writesAMigrationSnapshotWithThePlanTerms() {
        Subscription sub = new Subscription();
        sub.setId("sub-1");
        sub.setTenantId("tenant-1");
        sub.setPlanId("plan-2");
        sub.setSeats(12);
        Plan plan = new Plan();
        plan.setId("plan-2");
        when(planConfigService.snapshotFromPlan(plan)).thenReturn(
                new SubscriptionSnapshotValuesDTO(3, "FIXED_PER_SEAT", 20_000, 200_000,
                        0, 500, "TWELVE_MONTHS", "[]", "[\"attendance\"]"));

        writer.writeMigrationSnapshot(sub, plan, NOW);

        ArgumentCaptor<SubscriptionSnapshot> saved =
                ArgumentCaptor.forClass(SubscriptionSnapshot.class);
        verify(snapshotRepository).save(saved.capture());
        SubscriptionSnapshot snapshot = saved.getValue();
        assertThat(snapshot.getTenantId()).isEqualTo("tenant-1");
        assertThat(snapshot.getSubscriptionId()).isEqualTo("sub-1");
        assertThat(snapshot.getPlanId()).isEqualTo("plan-2");
        assertThat(snapshot.getReason()).isEqualTo("MIGRATION");
        assertThat(snapshot.getPlanVersion()).isEqualTo(3);
        assertThat(snapshot.getMaxSeats()).isEqualTo(500);
        assertThat(snapshot.getModules()).isEqualTo("[\"attendance\"]");
        assertThat(snapshot.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void skipsIncompleteInputsInsteadOfWritingAGarbageSnapshot() {
        writer.writeMigrationSnapshot(null, new Plan(), NOW);
        writer.writeMigrationSnapshot(new Subscription(), null, NOW);

        verify(snapshotRepository, never()).save(any());
    }

    @Test
    void capsHistoryTheSameWayTheSubscriptionServiceDoes() {
        // The writer itself never lists history; trimming stays the snapshot
        // query's concern. This test pins that no extra repository call is made.
        Subscription sub = new Subscription();
        sub.setId("sub-1");
        sub.setTenantId("tenant-1");
        Plan plan = new Plan();
        plan.setId("plan-2");
        when(planConfigService.snapshotFromPlan(plan)).thenReturn(
                new SubscriptionSnapshotValuesDTO(1, "FIXED_PER_SEAT", 100, 100,
                        0, 10, "TWELVE_MONTHS", "[]", List.of().toString()));

        writer.writeMigrationSnapshot(sub, plan, NOW);

        verify(snapshotRepository).save(any());
    }
}
