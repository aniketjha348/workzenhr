package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.billing.application.ModuleCatalogService;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Billing-owned adapter for {@link TenantEntitlementPort}. Trial provisioning
 * is idempotent per tenant (one subscription per tenant, unique constraint):
 * a second call for the same tenant returns the existing entitlement instead
 * of creating a duplicate.
 */
@Component
public class TenantEntitlementPortAdapter implements TenantEntitlementPort {

    private static final long TRIAL_DAYS = 14;
    private static final long PERIOD_DAYS = 30;
    /** Perpetual free-plan horizon (~10 years); the lifecycle job tops it up. */
    private static final long PERPETUAL_DAYS = 3650;

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final SubscriptionSnapshotRepository snapshotRepository;
    private final ModuleCatalogService moduleCatalogService;

    @Autowired
    public TenantEntitlementPortAdapter(SubscriptionRepository subscriptionRepository,
                                        PlanRepository planRepository,
                                        SubscriptionSnapshotRepository snapshotRepository,
                                        ModuleCatalogService moduleCatalogService) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.snapshotRepository = snapshotRepository;
        this.moduleCatalogService = moduleCatalogService;
    }

    /** Compatibility constructor for focused unit tests without snapshot storage. */
    TenantEntitlementPortAdapter(SubscriptionRepository subscriptionRepository,
                                 PlanRepository planRepository,
                                 ModuleCatalogService moduleCatalogService) {
        this(subscriptionRepository, planRepository, null, moduleCatalogService);
    }

    @Override
    public Optional<Entitlement> provisionTrial(String tenantId, String planKey, Instant now) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant is required.");
        }
        Optional<Subscription> existing = subscriptionRepository.findByTenantId(tenantId);
        if (existing.isPresent()) {
            return Optional.of(toEntitlement(existing.get()));
        }
        String key = planKey == null ? "" : planKey.trim();
        Plan plan = planRepository.findByKey(key)
                .filter(Plan::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                        "Plan '" + key + "' does not exist or is inactive."));
        Instant start = now == null ? Instant.now() : now;
        Subscription sub = new Subscription();
        sub.setTenantId(tenantId);
        sub.setPlanId(plan.getId());
        sub.setBillingCycle("MONTHLY");
        sub.setStartedAt(start);
        sub.setCreatedAt(start);
        sub.setUpdatedAt(start);
        if (isFreePlan(plan)) {
            // Starter (any zero-priced plan) is a perpetual free workspace:
            // ACTIVE with no trial, so trial expiry can never lock it out.
            sub.setStatus("ACTIVE");
            sub.setTrialEndsAt(null);
            sub.setSeats(plan.getMaxSeats() > 0
                    ? plan.getMaxSeats() : Math.max(1, plan.getIncludedSeats()));
            sub.setCurrentPeriodEnd(start.plus(PERPETUAL_DAYS, ChronoUnit.DAYS));
        } else {
            sub.setStatus("TRIAL");
            sub.setSeats(plan.getIncludedSeats() > 0 ? plan.getIncludedSeats() : plan.getMaxSeats());
            sub.setTrialEndsAt(start.plus(TRIAL_DAYS, ChronoUnit.DAYS));
            sub.setCurrentPeriodEnd(start.plus(PERIOD_DAYS, ChronoUnit.DAYS));
        }
        return Optional.of(toEntitlement(subscriptionRepository.save(sub)));
    }

    @Override
    public boolean isFreePlan(String planKey) {
        if (planKey == null || planKey.isBlank()) {
            return false;
        }
        return planRepository.findByKey(planKey.trim())
                .filter(Plan::isActive)
                .map(TenantEntitlementPortAdapter::isFreePlan)
                .orElse(false);
    }

    /** True only when every canonical and legacy price field is zero. */
    static boolean isFreePlan(Plan plan) {
        return plan != null
                && plan.getPerSeatMonthlyPaise() <= 0
                && plan.getPerSeatYearlyPaise() <= 0
                && plan.getPriceMonthly() <= 0
                && plan.getPriceYearly() <= 0;
    }

    @Override
    public Optional<Entitlement> findByTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return Optional.empty();
        }
        return subscriptionRepository.findByTenantId(tenantId).map(this::toEntitlement);
    }

    @Override
    public List<String> planModules(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return List.of();
        }
        Optional<Subscription> subscription = subscriptionRepository.findByTenantId(tenantId);
        if (subscription.isEmpty()) {
            return List.of();
        }
        String planId = subscription.get().getPlanId();
        Optional<Plan> plan = planId == null ? Optional.empty() : planRepository.findById(planId);
        if (plan.isEmpty()) {
            return List.of();
        }
        // The latest immutable subscription snapshot wins over current plan
        // edits. This preserves grandfathered entitlements after repricing or
        // a platform plan change.
        String snapshotModules = snapshotRepository == null
                ? null
                : snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc(tenantId)
                        .map(SubscriptionSnapshot::getModules)
                        .orElse(null);
        return moduleCatalogService.resolveEntitledModules(
                snapshotModules, plan.get().getModules(), plan.get().getKey());
    }

    @Override
    public Optional<Integer> seatLimit(String tenantId) {
        return findByTenantId(tenantId).map(Entitlement::seats).filter(seats -> seats != null && seats > 0);
    }

    private Entitlement toEntitlement(Subscription sub) {
        Plan plan = sub.getPlanId() == null ? null : planRepository.findById(sub.getPlanId()).orElse(null);
        return new Entitlement(
                sub.getId(), sub.getPlanId(),
                plan == null ? null : plan.getName(),
                plan == null ? null : plan.getKey(),
                sub.getStatus(), sub.getBillingCycle(), sub.getSeats(),
                sub.getStartedAt(), sub.getTrialEndsAt(), sub.getCurrentPeriodEnd(), sub.getCancelledAt());
    }
}
