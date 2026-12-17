package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.billing.application.ModuleCatalogService;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.platform.tenant.TenantEntitlementPort;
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

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final ModuleCatalogService moduleCatalogService;
    private final SubscriptionSnapshotRepository snapshotRepository;

    public TenantEntitlementPortAdapter(SubscriptionRepository subscriptionRepository,
                                        PlanRepository planRepository,
                                        ModuleCatalogService moduleCatalogService,
                                        SubscriptionSnapshotRepository snapshotRepository) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.moduleCatalogService = moduleCatalogService;
        this.snapshotRepository = snapshotRepository;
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
        sub.setStatus("TRIAL");
        sub.setBillingCycle("MONTHLY");
        sub.setSeats(plan.getIncludedSeats() > 0 ? plan.getIncludedSeats() : plan.getMaxSeats());
        sub.setStartedAt(start);
        sub.setTrialEndsAt(start.plus(TRIAL_DAYS, ChronoUnit.DAYS));
        sub.setCurrentPeriodEnd(start.plus(PERIOD_DAYS, ChronoUnit.DAYS));
        sub.setCreatedAt(start);
        sub.setUpdatedAt(start);
        return Optional.of(toEntitlement(subscriptionRepository.save(sub)));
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
        if (!subscriptionAllowsModuleAccess(subscription.get(), Instant.now())) {
            return moduleCatalogService.alwaysOnModules();
        }
        String planId = subscription.get().getPlanId();
        Optional<Plan> plan = planId == null ? Optional.empty() : planRepository.findById(planId);
        if (plan.isEmpty()) {
            return List.of();
        }
        // A frozen subscription snapshot wins over mutable plan catalog data.
        String snapshotModules = snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc(tenantId)
                .map(SubscriptionSnapshot::getModules)
                .orElse(null);
        return moduleCatalogService.resolveEntitledModules(
                snapshotModules, plan.get().getModules(), plan.get().getKey());
    }

    @Override
    public Optional<String> gatedModuleFromPath(String pathname) {
        return moduleCatalogService.gatedModuleFromPath(pathname);
    }

    @Override
    public boolean isModuleEntitled(String tenantId, String moduleKey, Instant now) {
        if (tenantId == null || tenantId.isBlank() || moduleKey == null || moduleKey.isBlank()) {
            return false;
        }
        Instant checkedAt = now == null ? Instant.now() : now;
        Subscription subscription = subscriptionRepository.findByTenantId(tenantId).orElse(null);
        if (!subscriptionAllowsModuleAccess(subscription, checkedAt)) {
            return false;
        }
        Plan plan = subscription.getPlanId() == null
                ? null : planRepository.findById(subscription.getPlanId()).orElse(null);
        if (plan == null) {
            return false;
        }
        String snapshotModules = snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc(tenantId)
                .map(SubscriptionSnapshot::getModules)
                .orElse(null);
        return moduleCatalogService.resolveEntitledModules(
                snapshotModules, plan.getModules(), plan.getKey()).contains(moduleKey);
    }

    /**
     * Access policy for paid/gated modules: TRIAL is valid until trialEndsAt;
     * ACTIVE is valid until currentPeriodEnd; CANCELLED remains usable until
     * the already-paid period ends. Past-due, expired, suspended, unknown and
     * missing states fail closed. No implicit payment grace period is granted.
     */
    private static boolean subscriptionAllowsModuleAccess(Subscription subscription, Instant now) {
        if (subscription == null || subscription.getStatus() == null) {
            return false;
        }
        String status = subscription.getStatus().trim().toUpperCase(java.util.Locale.ROOT);
        if ("TRIAL".equals(status)) {
            return subscription.getTrialEndsAt() != null && now.isBefore(subscription.getTrialEndsAt());
        }
        if ("ACTIVE".equals(status) || "CANCELLED".equals(status)) {
            return subscription.getCurrentPeriodEnd() != null && now.isBefore(subscription.getCurrentPeriodEnd());
        }
        return false;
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
