package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Subscription operations — port of TS
 * {@code services/subscription.service.server.ts} and its split siblings
 * (query / patch / renew / snapshot).
 *
 * <p>Rules kept: plan change creates an atomic MIGRATION snapshot in the
 * same transaction; seat-cap guard against the governing snapshot
 * (migrating plan's cap, else latest snapshot's cap, else legacy uncapped);
 * REPRICE is the only way existing subscriptions adopt new plan terms;
 * snapshot history capped at 20, latest first.
 *
 * <p>Fail-closed renew: TS production renewals refuse with
 * {@code PAYMENTS_NOT_CONFIGURED} (503) rather than extending a period for
 * free or fabricating a PAID console payment — mirrored here
 * unconditionally (no verified gateway exists, see
 * {@code RazorpayServiceImpl}). The pure period maths lives in
 * {@code SubscriptionPeriodCalculator}. The TS invoice advisory lock is
 * deferred with the gateway path.
 *
 * <p>Tenant display fields come from the foundation {@link TenantDirectoryPort}
 * (name/slug; the TS {@code "—"} fallback still applies when the tenant row
 * is missing), and tenant-name search resolves through the same port instead
 * of being refused. Still deferred (never faked): the TS deleted-tenant
 * guards (409) and platform audits + snapshot {@code createdByEmail}.
 */
@Service
@Transactional(readOnly = true)
public class SubscriptionServiceImpl implements SubscriptionService {

    /** TS null-tenant display fallback (em dash, U+2014). */
    static final String TENANT_FALLBACK = "\u2014";

    private static final int SNAPSHOT_LIMIT = 20;

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final SubscriptionSnapshotRepository snapshotRepository;
    private final PlanConfigService planConfigService;
    private final TenantDirectoryPort tenantDirectoryPort; // null = display fallbacks (unit tests)
    private final Clock clock;

    @Autowired
    public SubscriptionServiceImpl(SubscriptionRepository subscriptionRepository,
                                   PlanRepository planRepository,
                                   SubscriptionSnapshotRepository snapshotRepository,
                                   PlanConfigService planConfigService,
                                   TenantDirectoryPort tenantDirectoryPort) {
        this(subscriptionRepository, planRepository, snapshotRepository, planConfigService,
                tenantDirectoryPort, Clock.systemUTC());
    }

    SubscriptionServiceImpl(SubscriptionRepository subscriptionRepository,
                            PlanRepository planRepository,
                            SubscriptionSnapshotRepository snapshotRepository,
                            PlanConfigService planConfigService,
                            Clock clock) {
        this(subscriptionRepository, planRepository, snapshotRepository, planConfigService, null, clock);
    }

    SubscriptionServiceImpl(SubscriptionRepository subscriptionRepository,
                            PlanRepository planRepository,
                            SubscriptionSnapshotRepository snapshotRepository,
                            PlanConfigService planConfigService,
                            TenantDirectoryPort tenantDirectoryPort,
                            Clock clock) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.snapshotRepository = snapshotRepository;
        this.planConfigService = planConfigService;
        this.tenantDirectoryPort = tenantDirectoryPort;
        this.clock = clock;
    }

    @Override
    public SubscriptionListResponseDTO listSubscriptions(SubscriptionListQueryDTO query) {
        SubscriptionListQueryDTO safeQuery = query != null
                ? query
                : new SubscriptionListQueryDTO(null, null, 1, 15);
        int page = Math.max(1, safeQuery.page());
        int pageSize = safeQuery.pageSize() < 1 ? 15 : Math.min(safeQuery.pageSize(), 100);
        Pageable pageable = PageRequest.of(page - 1, pageSize, Sort.by("createdAt").descending());

        List<String> tenantScope = null;
        if (safeQuery.search() != null && !safeQuery.search().isBlank()) {
            tenantScope = resolveTenantSearch(safeQuery.search());
            if (tenantScope.isEmpty()) {
                // No tenant matches the search: an empty page, never the whole list.
                return new SubscriptionListResponseDTO(List.of(), 0, page, pageSize);
            }
        }
        boolean hasStatus = safeQuery.status() != null && !safeQuery.status().isBlank();
        Page<Subscription> result;
        if (tenantScope != null && hasStatus) {
            result = subscriptionRepository.findAllByStatusAndTenantIdIn(safeQuery.status(), tenantScope, pageable);
        } else if (tenantScope != null) {
            result = subscriptionRepository.findAllByTenantIdIn(tenantScope, pageable);
        } else if (hasStatus) {
            result = subscriptionRepository.findAllByStatus(safeQuery.status(), pageable);
        } else {
            result = subscriptionRepository.findAll(pageable);
        }

        List<Subscription> content = result.getContent();
        java.util.Map<String, TenantDirectoryEntry> tenants = tenantsById(content);
        java.util.Map<String, Plan> plans = plansById(content);
        List<SubscriptionDTO> rows = content.stream()
                .map(sub -> toDTO(sub, plans.get(sub.getPlanId()),
                        nameOf(tenants, sub.getTenantId()), slugOf(tenants, sub.getTenantId())))
                .toList();
        return new SubscriptionListResponseDTO(rows, result.getTotalElements(), page, pageSize);
    }

    @Override
    @Transactional
    public SubscriptionDTO patchSubscription(String id, SubscriptionPatchRequest request) {
        Subscription sub = subscriptionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Subscription not found."));
        SubscriptionPatchRequest safeRequest = request != null
                ? request
                : new SubscriptionPatchRequest(null, null, null, null);
        Instant now = Instant.now(clock);

        Plan migratedPlan = null;
        if (safeRequest.planKey() != null) {
            Plan plan = planRepository.findByKey(safeRequest.planKey())
                    .orElseThrow(() -> new BusinessException(
                            "PLAN_NOT_FOUND", 404, "No plan with that key exists."));
            if (!plan.getId().equals(sub.getPlanId())) {
                if (!plan.isActive()) {
                    throw new BusinessException(
                            "PLAN_INACTIVE", 422, "Only an active plan can be assigned to a subscription.");
                }
                sub.setPlanId(plan.getId());
                migratedPlan = plan;
            }
        }
        if (safeRequest.status() != null && !safeRequest.status().equals(sub.getStatus())) {
            boolean wasCancelled = "CANCELLED".equals(sub.getStatus());
            sub.setStatus(safeRequest.status());
            if ("CANCELLED".equals(safeRequest.status())) {
                sub.setCancelledAt(now);
            } else if (wasCancelled) {
                sub.setCancelledAt(null);
            }
        }
        if (safeRequest.billingCycle() != null
                && !safeRequest.billingCycle().equals(sub.getBillingCycle())) {
            sub.setBillingCycle(safeRequest.billingCycle());
        }
        if (safeRequest.seats() != null && safeRequest.seats() != sub.getSeats()) {
            sub.setSeats(safeRequest.seats());
        }

        // Seat-cap guard: when snapshot terms govern entitlement (an
        // existing snapshot, or the MIGRATION snapshot this request would
        // create), seats above the cap are refused instead of sold.
        // Legacy subscriptions without any snapshot stay uncapped (TS).
        int resultingSeats = safeRequest.seats() != null ? safeRequest.seats() : sub.getSeats();
        Integer seatCap = migratedPlan != null
                ? migratedPlan.getMaxSeats()
                : snapshotRepository.findTopBySubscriptionIdOrderByCreatedAtDesc(sub.getId())
                        .map(SubscriptionSnapshot::getMaxSeats)
                        .orElse(null);
        if (seatCap != null && resultingSeats > seatCap) {
            throw new BusinessException(
                    "SEAT_LIMIT",
                    422,
                    "This plan allows up to " + seatCap + " seats; " + resultingSeats
                            + " were requested. Adjust the seat count to continue.");
        }

        sub.setUpdatedAt(now);
        Subscription saved = subscriptionRepository.save(sub);

        // Plan change = terms migration: freeze the new plan's terms into
        // an immutable MIGRATION snapshot in the same transaction.
        if (migratedPlan != null) {
            snapshotRepository.save(newSnapshot(sub, migratedPlan, "MIGRATION", now));
        }
        Plan currentPlan = planRepository.findById(saved.getPlanId()).orElse(null);
        return toDTO(saved, currentPlan);
    }

    @Override
    public RenewSubscriptionResultDTO renewSubscription(String id) {
        Subscription sub = subscriptionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Subscription not found."));
        // TS checks the deleted-tenant guard before this; that lookup needs
        // the tenant module and is deferred (see class javadoc).
        if ("CANCELLED".equals(sub.getStatus())) {
            throw new BusinessException(
                    "INVALID_STATE",
                    409,
                    "A cancelled subscription cannot be renewed; reactivate it first.");
        }
        // Fail closed: no verified gateway confirmation path exists, so a
        // production renewal must not extend the period or mark anything
        // paid (TS PAYMENTS_NOT_CONFIGURED gate; TS integration oracle
        // asserts exactly this 503 and an untouched subscription).
        throw new BusinessException(
                "PAYMENTS_NOT_CONFIGURED",
                503,
                "Verified gateway confirmation is not wired for renewals yet, "
                        + "so production renewals cannot be recorded as paid.");
    }

    @Override
    @Transactional
    public RepriceResultDTO repriceSubscription(String id) {
        Subscription sub = subscriptionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Subscription not found."));
        if ("CANCELLED".equals(sub.getStatus())) {
            throw new BusinessException(
                    "INVALID_STATE",
                    409,
                    "A cancelled subscription cannot be repriced; reactivate it first.");
        }
        Plan plan = planRepository.findById(sub.getPlanId())
                .orElseThrow(() -> new BusinessException(
                        "NOT_FOUND", 404, "Plan not found for this subscription."));
        SubscriptionSnapshot saved = snapshotRepository.save(
                newSnapshot(sub, plan, "REPRICE", Instant.now(clock)));
        return new RepriceResultDTO(toSnapshotDTO(saved));
    }

    @Override
    public SnapshotListResponseDTO listSnapshots(String id) {
        if (!subscriptionRepository.existsById(id)) {
            throw new BusinessException("NOT_FOUND", 404, "Subscription not found.");
        }
        List<SubscriptionSnapshotDTO> rows = snapshotRepository
                .findAllBySubscriptionIdOrderByCreatedAtDesc(id)
                .stream()
                .limit(SNAPSHOT_LIMIT)
                .map(SubscriptionServiceImpl::toSnapshotDTO)
                .toList();
        return new SnapshotListResponseDTO(rows);
    }

    // ------------------------------------------------------------------
    // Mapping helpers
    // ------------------------------------------------------------------

    /** TS {@code toSubscriptionDTO} with the null-tenant fallback (see class javadoc). */
    static SubscriptionDTO toDTO(Subscription sub, Plan plan) {
        return toDTO(sub, plan, TENANT_FALLBACK, TENANT_FALLBACK);
    }

    static SubscriptionDTO toDTO(Subscription sub, Plan plan, String tenantName, String tenantSlug) {
        return new SubscriptionDTO(
                sub.getId(),
                sub.getTenantId(),
                tenantName != null ? tenantName : TENANT_FALLBACK,
                tenantSlug != null ? tenantSlug : TENANT_FALLBACK,
                sub.getPlanId(),
                plan != null ? plan.getName() : TENANT_FALLBACK,
                plan != null ? plan.getKey() : TENANT_FALLBACK,
                sub.getStatus(),
                sub.getBillingCycle(),
                sub.getSeats(),
                sub.getStartedAt(),
                sub.getTrialEndsAt(),
                sub.getCurrentPeriodEnd(),
                sub.getCancelledAt());
    }

    static SubscriptionSnapshotDTO toSnapshotDTO(SubscriptionSnapshot snapshot) {
        return new SubscriptionSnapshotDTO(
                snapshot.getId(),
                snapshot.getReason(),
                snapshot.getPlanVersion(),
                snapshot.getPricingModel(),
                snapshot.getPerSeatMonthlyPaise(),
                snapshot.getPerSeatYearlyPaise(),
                snapshot.getIncludedSeats(),
                snapshot.getMaxSeats(),
                snapshot.getAnnualPolicy(),
                BillingJson.parseTiersSafe(snapshot.getTiersJson()),
                BillingJson.parseStringArraySafe(snapshot.getModules()),
                snapshot.getCreatedByEmail(),
                snapshot.getCreatedAt());
    }

    private SubscriptionSnapshot newSnapshot(
            Subscription sub, Plan plan, String reason, Instant now) {
        SubscriptionSnapshotValuesDTO values = planConfigService.snapshotFromPlan(plan);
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
        snapshot.setReason(reason);
        // createdByEmail deferred: TS takes it from the platform actor
        // context, which the skeleton deliberately does not carry here.
        snapshot.setCreatedAt(now);
        return snapshot;
    }

    /** Tenant ids matching a directory-name search; a missing port fails closed (no fake full list). */
    private List<String> resolveTenantSearch(String search) {
        if (tenantDirectoryPort == null) {
            throw new BusinessException("NOT_IMPLEMENTED", 501,
                    "Tenant-name search needs the tenant directory port.");
        }
        return tenantDirectoryPort.findIdsByNameContains(search, 200);
    }

    private java.util.Map<String, TenantDirectoryEntry> tenantsById(List<Subscription> rows) {
        if (tenantDirectoryPort == null || rows == null || rows.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (Subscription row : rows) {
            if (row.getTenantId() != null) {
                ids.add(row.getTenantId());
            }
        }
        java.util.Map<String, TenantDirectoryEntry> byId = new java.util.HashMap<>();
        for (TenantDirectoryEntry entry : tenantDirectoryPort.findByIds(ids)) {
            if (entry != null && entry.id() != null) {
                byId.put(entry.id(), entry);
            }
        }
        return byId;
    }

    private static String nameOf(java.util.Map<String, TenantDirectoryEntry> tenants, String tenantId) {
        TenantDirectoryEntry entry = tenantId == null ? null : tenants.get(tenantId);
        return entry == null ? null : entry.name();
    }

    private static String slugOf(java.util.Map<String, TenantDirectoryEntry> tenants, String tenantId) {
        TenantDirectoryEntry entry = tenantId == null ? null : tenants.get(tenantId);
        return entry == null ? null : entry.slug();
    }

    /** One query for every plan referenced by the page. */
    private java.util.Map<String, Plan> plansById(List<Subscription> rows) {
        if (rows == null || rows.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (Subscription row : rows) {
            if (row.getPlanId() != null) {
                ids.add(row.getPlanId());
            }
        }
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<String, Plan> byId = new java.util.HashMap<>();
        for (Plan plan : planRepository.findAllById(ids)) {
            if (plan != null && plan.getId() != null) {
                byId.put(plan.getId(), plan);
            }
        }
        return byId;
    }
}
