package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Freezes a subscription's new plan terms into a MIGRATION snapshot.
 *
 * <p>Why every plan change must call this: seat enforcement and module
 * entitlement prefer the <em>latest snapshot</em> over the live plan (they are
 * the grandfathering mechanism). A plan/seat change that only updates the
 * subscription row would leave an older snapshot governing the workspace -
 * keeping an old seat cap after an upgrade or old paid modules after a
 * downgrade. The operator patch path already snapshots; tenant self-serve
 * changes and lifecycle transitions use this writer.
 *
 * <p>Runs in the caller's transaction (no annotation), so the snapshot
 * commits or rolls back with the subscription change.
 */
@Service
public class SubscriptionSnapshotWriter {

    private final SubscriptionSnapshotRepository snapshotRepository;
    private final PlanConfigService planConfigService;

    public SubscriptionSnapshotWriter(SubscriptionSnapshotRepository snapshotRepository,
                                      PlanConfigService planConfigService) {
        this.snapshotRepository = snapshotRepository;
        this.planConfigService = planConfigService;
    }

    /** Writes one MIGRATION snapshot; incomplete inputs are skipped, never faked. */
    public void writeMigrationSnapshot(Subscription sub, Plan plan, Instant now) {
        if (sub == null || plan == null || sub.getId() == null || sub.getTenantId() == null) {
            return;
        }
        SubscriptionSnapshotValuesDTO values = planConfigService.snapshotFromPlan(plan);
        if (values == null) {
            return;
        }
        SubscriptionSnapshot snapshot = new SubscriptionSnapshot();
        snapshot.setTenantId(sub.getTenantId());
        snapshot.setSubscriptionId(sub.getId());
        snapshot.setPlanId(plan.getId());
        snapshot.setPlanVersion(values.planVersion());
        snapshot.setPricingModel(values.pricingModel());
        snapshot.setPerSeatMonthlyPaise(values.perSeatMonthlyPaise());
        snapshot.setPerSeatYearlyPaise(values.perSeatYearlyPaise());
        snapshot.setIncludedSeats(values.includedSeats());
        snapshot.setMaxSeats(values.maxSeats());
        snapshot.setAnnualPolicy(values.annualPolicy());
        snapshot.setTiersJson(values.tiersJson());
        snapshot.setModules(values.modules());
        snapshot.setReason("MIGRATION");
        // createdByEmail stays null here: the foundation actor context is not
        // available in background jobs (same documented gap as SubscriptionService).
        snapshot.setCreatedAt(now != null ? now : Instant.now());
        snapshotRepository.save(snapshot);
    }
}
