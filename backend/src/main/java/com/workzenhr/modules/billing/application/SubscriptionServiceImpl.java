package com.workzenhr.modules.billing.application;

import com.workzenhr.modules.billing.calculators.SubscriptionPeriodCalculator;
import com.workzenhr.modules.billing.domain.Payment;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.PaymentRepository;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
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
 * <p>Verified renewal (BILL-01): the bare {@code renewSubscription} call
 * carries no gateway proof and stays fail-closed ({@code PAYMENTS_NOT_CONFIGURED},
 * 503) rather than extending a period for free. Renewals go through
 * {@code createRenewalOrder} (server-priced gateway order + PENDING invoice),
 * then {@code confirmRenewal} (signature verified, gateway payment re-read for
 * captured status and exact amount) or the signature-verified Razorpay
 * webhook. Both paths share one settlement claim: the PENDING invoice is marked
 * PAID at most once (status-guarded update + unique gateway payment id) and the
 * period is extended only by the transaction that won the claim, so replays and
 * concurrent deliveries cannot double-extend. The period maths lives in
 * {@code SubscriptionPeriodCalculator}.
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
    private PaymentRepository paymentRepository; // optional (legacy tests)
    private RazorpayService razorpayService;       // optional (legacy tests)

    /** Verified renewal invoice lookup/claim; absent keeps the direct renew fail-closed. */
    @Autowired(required = false)
    public void setPaymentRepository(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    /** Gateway client for server-priced orders and signature verification; absent = fail-closed. */
    @Autowired(required = false)
    public void setRazorpayService(RazorpayService razorpayService) {
        this.razorpayService = razorpayService;
    }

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
        if (safeRequest.planKey() != null || safeRequest.status() != null
                || safeRequest.billingCycle() != null || safeRequest.seats() != null) {
            // Operator-driven change: recorded as a manual assignment on the
            // subscription, never presented as a paid invoice.
            sub.setAssignmentSource("MANUAL");
        }

        // Seat-cap guard: when snapshot terms govern entitlement (an
        // existing snapshot, or the MIGRATION snapshot this request would
        // create), seats above the cap are refused instead of sold.
        // Legacy subscriptions without any snapshot stay uncapped (TS).
        int resultingSeats = safeRequest.seats() != null ? safeRequest.seats() : sub.getSeats();
        Integer seatCap = migratedPlan != null
                ? Integer.valueOf(migratedPlan.getMaxSeats())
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
        // Fail closed: a bare renew call carries no gateway proof. Verified
        // renewals go through createRenewalOrder -> confirmRenewal (or the
        // signature-verified Razorpay webhook), so this entry point must
        // never extend the period or mark anything paid.
        throw new BusinessException(
                "PAYMENTS_NOT_CONFIGURED",
                503,
                "A renewal needs a verified gateway payment; use the renewal order and "
                        + "confirmation endpoints (or the Razorpay webhook).");
    }

    @Override
    @Transactional
    public RenewalOrderDTO createRenewalOrder(String id) {
        if (razorpayService == null || paymentRepository == null) {
            throw RazorpayServiceImpl.notConfigured();
        }
        Subscription sub = subscriptionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Subscription not found."));
        if ("CANCELLED".equals(sub.getStatus())) {
            throw new BusinessException(
                    "INVALID_STATE", 409,
                    "A cancelled subscription cannot be renewed; reactivate it first.");
        }
        Plan plan = planRepository.findById(sub.getPlanId())
                .orElseThrow(() -> new BusinessException(
                        "NOT_FOUND", 404, "Plan not found for this subscription."));
        // Server-side price only: the browser never supplies an amount.
        long amountPaise = renewalAmountPaise(plan, sub);
        RazorpayOrderDTO order = razorpayService.createOrder(new CreateRazorpayOrderRequestDTO(
                amountPaise,
                renewalReceipt(sub),
                Map.of("subscriptionId", sub.getId(), "tenantId", String.valueOf(sub.getTenantId()))));
        String keyId = razorpayService.publicKeyId();
        Instant now = Instant.now(clock);
        Payment payment = new Payment();
        payment.setTenantId(sub.getTenantId());
        payment.setSubscriptionId(sub.getId());
        payment.setInvoiceNumber(newInvoiceNumber(sub, now));
        payment.setAmount(BigDecimal.valueOf(amountPaise, 2));
        payment.setCurrency(order.currency() == null || order.currency().isBlank()
                ? "INR" : order.currency());
        payment.setStatus("PENDING");
        payment.setMethod("RAZORPAY");
        payment.setProvider("razorpay");
        payment.setProviderOrderId(order.id());
        payment.setPeriodMonth(now.atZone(ZoneOffset.UTC).getMonthValue());
        payment.setPeriodYear(now.atZone(ZoneOffset.UTC).getYear());
        payment.setCreatedAt(now);
        Payment saved = paymentRepository.save(payment);
        return new RenewalOrderDTO(
                order.id(),
                order.amount() > 0 ? order.amount() : amountPaise,
                saved.getCurrency(),
                keyId,
                saved.getId(),
                saved.getInvoiceNumber());
    }

    @Override
    @Transactional
    public RenewSubscriptionResultDTO confirmRenewal(String id, ConfirmRenewalRequest request) {
        if (razorpayService == null || paymentRepository == null) {
            throw RazorpayServiceImpl.notConfigured();
        }
        if (request == null || isBlank(request.razorpayOrderId())
                || isBlank(request.razorpayPaymentId()) || isBlank(request.razorpaySignature())) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "orderId, paymentId and signature are required.");
        }
        String orderId = request.razorpayOrderId().trim();
        String paymentId = request.razorpayPaymentId().trim();
        Subscription sub = subscriptionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Subscription not found."));
        if ("CANCELLED".equals(sub.getStatus())) {
            throw new BusinessException(
                    "INVALID_STATE", 409,
                    "A cancelled subscription cannot be renewed; reactivate it first.");
        }
        Payment payment = paymentRepository.findFirstByProviderOrderId(orderId)
                .orElseThrow(() -> new BusinessException(
                        "NOT_FOUND", 404, "Renewal order not found."));
        if (!id.equals(payment.getSubscriptionId())
                || !Objects.equals(sub.getTenantId(), payment.getTenantId())) {
            throw new BusinessException("NOT_FOUND", 404, "Renewal order not found.");
        }
        if (!razorpayService.verifyPaymentSignature(
                orderId, paymentId, request.razorpaySignature())) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                    "Payment signature could not be verified.");
        }
        // Server-side gateway truth: never trust the browser's word that the
        // payment is captured or that the amount matches the invoice.
        RazorpayPaymentDTO gateway = razorpayService.fetchPayment(paymentId);
        if (!orderId.equals(gateway.orderId())) {
            throw new BusinessException("INVALID_STATE", 409,
                    "The payment does not belong to this order.");
        }
        boolean captured = gateway.captured() || "captured".equalsIgnoreCase(gateway.status());
        if (!captured) {
            throw new BusinessException("INVALID_STATE", 409,
                    "The payment is not captured yet; retry after the gateway confirms it.");
        }
        long expected = expectedPaise(payment);
        if (gateway.amount() != expected) {
            paymentRepository.markPendingPaymentFailed(payment.getId(),
                    "Gateway amount " + gateway.amount() + " paise does not match invoice "
                            + expected + " paise.");
            throw new BusinessException("AMOUNT_MISMATCH", 409,
                    "The paid amount does not match the renewal invoice.");
        }
        if (!settleRenewal(orderId, paymentId, gateway.amount(), Instant.now(clock))) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This payment could not be settled; it may already have been processed.");
        }
        Subscription refreshed = subscriptionRepository.findById(id).orElse(sub);
        Plan plan = refreshed.getPlanId() == null
                ? null : planRepository.findById(refreshed.getPlanId()).orElse(null);
        Payment settled = paymentRepository.findFirstByProviderPaymentId(paymentId).orElse(payment);
        return new RenewSubscriptionResultDTO(
                toDTO(refreshed, plan), toPaymentDTO(settled, refreshed, plan));
    }

    @Override
    @Transactional
    public boolean settleVerifiedRenewal(String orderId, String paymentId, long amountPaise) {
        if (paymentRepository == null) {
            return false;
        }
        return settleRenewal(orderId, paymentId, amountPaise, Instant.now(clock));
    }

    @Override
    @Transactional
    public boolean markRenewalPaymentFailed(String orderId, String reason) {
        if (paymentRepository == null || isBlank(orderId)) {
            return false;
        }
        Payment payment = paymentRepository.findFirstByProviderOrderId(orderId.trim()).orElse(null);
        if (payment == null || !"PENDING".equals(payment.getStatus())) {
            return false;
        }
        String detail = isBlank(reason)
                ? "Payment failed at the gateway." : truncate(reason.trim(), 255);
        return paymentRepository.markPendingPaymentFailed(payment.getId(), detail) > 0;
    }

    /**
     * The one settlement path shared by checkout confirmation and the webhook.
     * Claims the PENDING invoice atomically (status-guarded update, unique
     * payment id) and extends the period only when this transaction won the
     * claim. Replays return true without touching the subscription again.
     */
    private boolean settleRenewal(String orderId, String paymentId, long amountPaise, Instant now) {
        if (isBlank(orderId) || isBlank(paymentId)) {
            return false;
        }
        Payment payment = paymentRepository.findFirstByProviderOrderId(orderId.trim())
                .orElseGet(() -> paymentRepository.findFirstByProviderLinkId(orderId.trim())
                        .orElse(null));
        if (payment == null) {
            return false;
        }
        if ("PAID".equals(payment.getStatus())) {
            // Replay of an already-settled event: idempotent success only for
            // the same gateway payment id.
            return paymentId.trim().equals(payment.getProviderPaymentId());
        }
        if (!"PENDING".equals(payment.getStatus())) {
            return false;
        }
        long expected = expectedPaise(payment);
        if (amountPaise <= 0) {
            // No positive gateway amount proof (an incomplete webhook payload
            // must never settle a priced invoice).
            return false;
        }
        if (amountPaise != expected) {
            paymentRepository.markPendingPaymentFailed(payment.getId(),
                    "Gateway amount " + amountPaise + " paise does not match invoice "
                            + expected + " paise.");
            return false;
        }
        int claimed = paymentRepository.claimVerifiedPayment(
                payment.getId(), paymentId.trim(), now);
        if (claimed == 0) {
            // Lost the race (concurrent confirm/webhook): success only if the
            // same payment id won it.
            return paymentRepository.findFirstByProviderPaymentId(paymentId.trim()).isPresent();
        }
        Subscription sub = payment.getSubscriptionId() == null
                ? null
                : subscriptionRepository.findById(payment.getSubscriptionId()).orElse(null);
        if (sub != null) {
            if (!isBlank(payment.getPendingPlanId())) {
                // This invoice paid for a plan change: apply it now, in the
                // same transaction that won the settlement claim, starting a
                // full cycle from today.
                sub.setPlanId(payment.getPendingPlanId());
                if (payment.getPendingSeats() != null && payment.getPendingSeats() > 0) {
                    sub.setSeats(payment.getPendingSeats());
                }
                if (!isBlank(payment.getPendingBillingCycle())) {
                    sub.setBillingCycle(payment.getPendingBillingCycle());
                }
                sub.setStatus("ACTIVE");
                sub.setTrialEndsAt(null);
                sub.setGraceEndsAt(null);
                sub.setCancelAtPeriodEnd(false);
                sub.setScheduledPlanId(null);
                sub.setScheduledSeats(null);
                sub.setScheduledBillingCycle(null);
                sub.setTrialReminderSentAt(null);
                sub.setRenewalReminderSentAt(null);
                sub.setPaymentFailedReminderSentAt(null);
                sub.setExpiryReminderSentAt(null);
                sub.setAssignmentSource(null);
                sub.setCurrentPeriodEnd(SubscriptionPeriodCalculator.nextPeriodEnd(
                        now, sub.getBillingCycle(), now));
                Plan pendingPlan = planRepository.findById(payment.getPendingPlanId()).orElse(null);
                if (pendingPlan != null && snapshotRepository != null && planConfigService != null) {
                    // The paid plan's terms become the governing snapshot, so
                    // seat enforcement and modules stop reading the old plan.
                    snapshotRepository.save(newSnapshot(sub, pendingPlan, "MIGRATION", now));
                }
            } else {
                sub.setCurrentPeriodEnd(SubscriptionPeriodCalculator.nextPeriodEnd(
                        sub.getCurrentPeriodEnd(), sub.getBillingCycle(), now));
                if ("TRIAL".equals(sub.getStatus()) || "PAST_DUE".equals(sub.getStatus())) {
                    sub.setStatus("ACTIVE");
                }
                sub.setGraceEndsAt(null);
                sub.setRenewalReminderSentAt(null);
                sub.setPaymentFailedReminderSentAt(null);
            }
            sub.setUpdatedAt(now);
            subscriptionRepository.save(sub);
        }
        return true;
    }

    /** Invoice amount in paise (never reinterpreted from a client value). */
    private static long expectedPaise(Payment payment) {
        return payment.getAmount() == null ? 0 : payment.getAmount().movePointRight(2).longValueExact();
    }

    /** Server-side renewal price: per-seat paise for the cycle, legacy rupee fallback. */
    private static long renewalAmountPaise(Plan plan, Subscription sub) {
        boolean yearly = "YEARLY".equals(sub.getBillingCycle());
        int perSeat = yearly ? plan.getPerSeatYearlyPaise() : plan.getPerSeatMonthlyPaise();
        if (perSeat <= 0) {
            perSeat = (yearly ? plan.getPriceYearly() : plan.getPriceMonthly()) * 100;
        }
        if (perSeat <= 0) {
            throw new BusinessException("FREE_PLAN", 422,
                    "The free plan does not need a payment.");
        }
        return (long) perSeat * Math.max(1, sub.getSeats());
    }

    /** Razorpay receipts cap at 40 chars. */
    private static String renewalReceipt(Subscription sub) {
        String receipt = "renewal_" + (sub.getId() == null ? "unknown" : sub.getId());
        return receipt.length() > 40 ? receipt.substring(0, 40) : receipt;
    }

    private static String newInvoiceNumber(Subscription sub, Instant now) {
        String tenant = sub.getTenantId() == null
                ? "TENANT" : sub.getTenantId().replaceAll("[^A-Za-z0-9]", "");
        if (tenant.length() > 8) {
            tenant = tenant.substring(0, 8);
        }
        String day = java.time.LocalDate.ofInstant(now, ZoneOffset.UTC)
                .toString().replace("-", "");
        return "INV-" + day + "-" + tenant.toUpperCase(Locale.ROOT) + "-"
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    /** Payment DTO for the renewal response (tenant display fields via the directory port). */
    private PaymentDTO toPaymentDTO(Payment payment, Subscription sub, Plan plan) {
        String tenantName = TENANT_FALLBACK;
        String tenantSlug = TENANT_FALLBACK;
        if (tenantDirectoryPort != null && payment.getTenantId() != null) {
            TenantDirectoryEntry tenant =
                    tenantDirectoryPort.findById(payment.getTenantId()).orElse(null);
            if (tenant != null) {
                tenantName = tenant.name() != null ? tenant.name() : TENANT_FALLBACK;
                tenantSlug = tenant.slug() != null ? tenant.slug() : TENANT_FALLBACK;
            }
        }
        return new PaymentDTO(
                payment.getId(),
                payment.getTenantId(),
                tenantName,
                tenantSlug,
                payment.getInvoiceNumber(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getMethod(),
                payment.getProvider(),
                payment.getProviderRef(),
                payment.getPeriodMonth(),
                payment.getPeriodYear(),
                payment.getFailureReason(),
                payment.getPaidAt(),
                payment.getCreatedAt(),
                sub != null ? sub.getSeats() : null,
                plan != null ? plan.getName() : null);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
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
