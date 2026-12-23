package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;

/**
 * Genuine seat enforcement (Wave BI) — counts non-EXITED, non-deleted
 * employees against the tenant's subscription limit using the foundation
 * {@link EmployeeDirectoryPort} (no business-module import).
 *
 * <p>Limit side: subscription {@code seats} bounded by the latest
 * subscription snapshot's {@code maxSeats} (falling back to the plan's
 * {@code maxEmployees}) via {@link SubscriptionPolicyServiceImpl#effectiveSeatLimit}.
 * When no subscription row exists or the effective limit is null/<=0 the
 * check fails OPEN, matching TS {@code effectiveSeatLimit} returning null.
 *
 * <p>In-transaction variant takes a per-tenant Postgres advisory lock so
 * concurrent creates cannot both pass the check; the lock is taken only
 * when running inside an active transaction with an EntityManager bound.
 */
@Service
public class SeatEnforcementServiceImpl implements SeatEnforcementService {

    private static final String SEAT_LIMIT_CODE = "SEAT_LIMIT";

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final SubscriptionSnapshotRepository snapshotRepository;
    private final SubscriptionPolicyService subscriptionPolicyService;
    private final EmployeeDirectoryPort employeeDirectoryPort;

    @PersistenceContext
    private EntityManager entityManager;

    public SeatEnforcementServiceImpl() {
        this(null, null, null, null, null);
    }

    @Autowired
    public SeatEnforcementServiceImpl(SubscriptionRepository subscriptionRepository,
                                      PlanRepository planRepository,
                                      SubscriptionSnapshotRepository snapshotRepository,
                                      SubscriptionPolicyService subscriptionPolicyService,
                                      EmployeeDirectoryPort employeeDirectoryPort) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.snapshotRepository = snapshotRepository;
        this.subscriptionPolicyService = subscriptionPolicyService;
        this.employeeDirectoryPort = employeeDirectoryPort;
    }

    @Override
    public Integer remainingSeats(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        Integer limit = effectiveLimit(tenantId);
        if (limit == null || limit <= 0) {
            return null;
        }
        long used = (employeeDirectoryPort == null) ? 0 : employeeDirectoryPort.countActiveEmployees(tenantId);
        int remaining = limit - (int) Math.min(used, Integer.MAX_VALUE);
        return remaining < 0 ? 0 : remaining;
    }

    @Override
    public Integer effectiveSeatLimit(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        return effectiveLimit(tenantId);
    }

    @Override
    public void assertSeatAvailable(String tenantId, int needed) {
        check(tenantId, needed, false);
    }

    @Override
    public void assertSeatAvailableInTx(String tenantId, int needed) {
        check(tenantId, needed, true);
    }

    private void check(String tenantId, int needed, boolean inTx) {
        if (needed <= 0) {
            return;
        }
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        Integer limit = effectiveLimit(tenantId);
        if (limit == null || limit <= 0) {
            // No known limit: fail open (TS effectiveSeatLimit -> null).
            return;
        }
        if (inTx) {
            takeAdvisoryLock(tenantId);
        }
        long used = (employeeDirectoryPort == null) ? 0 : employeeDirectoryPort.countActiveEmployees(tenantId);
        if (used + needed > limit) {
            throw new BusinessException(SEAT_LIMIT_CODE, 403,
                    "Seat limit reached for tenant '" + tenantId + "': "
                            + used + " of " + limit + " seats used.");
        }
    }

    private Integer effectiveLimit(String tenantId) {
        if (subscriptionRepository == null) {
            return null;
        }
        Optional<Subscription> sub = subscriptionRepository.findByTenantId(tenantId);
        if (sub.isEmpty()) {
            return null;
        }
        Subscription subscription = sub.get();
        Plan plan = (planRepository == null || subscription.getPlanId() == null)
                ? null
                : planRepository.findById(subscription.getPlanId()).orElse(null);
        SubscriptionSnapshot snapshot = (snapshotRepository == null)
                ? null
                : snapshotRepository.findTopByTenantIdOrderByCreatedAtDesc(tenantId).orElse(null);
        Integer snapshotMaxSeats = (snapshot == null) ? null : snapshot.getMaxSeats();
        Integer planMaxEmployees = (plan == null) ? null : plan.getMaxEmployees();
        Integer seats = subscription.getSeats();
        return subscriptionPolicyService == null
                ? seats
                : subscriptionPolicyService.effectiveSeatLimit(
                        new EffectiveSeatLimitInputDTO(seats, planMaxEmployees, snapshotMaxSeats));
    }

    private void takeAdvisoryLock(String tenantId) {
        if (entityManager == null) {
            return;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return;
        }
        try {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:key))")
                    .setParameter("key", "seat:" + tenantId)
                    .getSingleResult();
        } catch (RuntimeException ignored) {
            // Lock is best-effort; never block enforcement on lock failures.
        }
    }
}
