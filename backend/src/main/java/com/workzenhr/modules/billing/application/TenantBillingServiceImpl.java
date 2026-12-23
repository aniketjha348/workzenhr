package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.billing.calculators.BillingProrationCalculator;
import com.workzenhr.modules.billing.calculators.PlanPricingFacts;
import com.workzenhr.modules.billing.calculators.SubscriptionPeriodCalculator;
import com.workzenhr.modules.billing.domain.Payment;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.infrastructure.PaymentRepository;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantDirectoryEntry;
import com.workzenhr.platform.tenant.TenantDirectoryPort;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tenant self-serve billing.
 *
 * <p>Quotes are server-computed from the live plan catalog and the tenant's
 * real employee count. A target that costs less than today is a downgrade:
 * it is scheduled for the period end (and refused while the workspace is over
 * the target's {@code maxSeats}/{@code maxEmployees}). Anything else is an
 * upgrade: when the proration credit covers it the plan applies immediately,
 * otherwise a hosted Razorpay Payment Link is created for the exact amount
 * due and the plan is applied only by verified settlement.
 *
 * <p>Proration credit is given only for an ACTIVE paid subscription; trials
 * and past-due workspaces have nothing paid to credit. Cycle length is the
 * documented 30/365-day approximation.
 */
@Service
@Transactional(readOnly = true)
public class TenantBillingServiceImpl implements TenantBillingService {

    private static final String CURRENCY = "INR";
    private static final int MAX_PAGE_SIZE = 100;
    /** Free plans keep a ~10-year period so they can never be locked out. */
    private static final long PERPETUAL_DAYS = 3650;

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final PaymentRepository paymentRepository;
    private final PlanConfigService planConfigService;
    private final PricingService pricingService;
    private final SeatEnforcementService seatEnforcementService;
    private final EmployeeDirectoryPort employeeDirectoryPort;
    private final TenantDirectoryPort tenantDirectoryPort;
    private final RazorpayService razorpayService;
    private final SubscriptionService subscriptionService;
    private final PaymentService paymentService;
    private final SubscriptionSnapshotWriter snapshotWriter;
    private final Clock clock;
    private final String tenantSuffix;
    private TenantAuditPort tenantAuditPort; // optional (unit tests)

    @Autowired
    public TenantBillingServiceImpl(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            PaymentRepository paymentRepository,
            PlanConfigService planConfigService,
            PricingService pricingService,
            SeatEnforcementService seatEnforcementService,
            EmployeeDirectoryPort employeeDirectoryPort,
            TenantDirectoryPort tenantDirectoryPort,
            RazorpayService razorpayService,
            SubscriptionService subscriptionService,
            PaymentService paymentService,
            SubscriptionSnapshotWriter snapshotWriter,
            Clock clock,
            @Value("${workzenhr.tenant.suffix:example.com}") String tenantSuffix) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.paymentRepository = paymentRepository;
        this.planConfigService = planConfigService;
        this.pricingService = pricingService;
        this.seatEnforcementService = seatEnforcementService;
        this.employeeDirectoryPort = employeeDirectoryPort;
        this.tenantDirectoryPort = tenantDirectoryPort;
        this.razorpayService = razorpayService;
        this.subscriptionService = subscriptionService;
        this.paymentService = paymentService;
        this.snapshotWriter = snapshotWriter;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.tenantSuffix = tenantSuffix == null ? "" : tenantSuffix.trim();
    }

    /** Audit writer; absent keeps unit tests and minimal embeddings working. */
    @Autowired(required = false)
    public void setTenantAuditPort(TenantAuditPort tenantAuditPort) {
        this.tenantAuditPort = tenantAuditPort;
    }

    @Override
    public TenantBillingSummaryDTO summary(String tenantId) {
        Subscription sub = requireSubscription(tenantId);
        Plan plan = planOf(sub);
        long active = activeEmployees(tenantId);
        Integer seatLimit = seatLimit(tenantId);
        Integer remaining = seatLimit == null
                ? null
                : Math.max(0, seatLimit - (int) Math.min(active, Integer.MAX_VALUE));
        String scheduledKey = sub.getScheduledPlanId() == null
                ? null
                : planRepository.findById(sub.getScheduledPlanId())
                        .map(Plan::getKey).orElse(null);
        return new TenantBillingSummaryDTO(
                sub.getId(),
                sub.getPlanId(),
                plan == null ? null : plan.getKey(),
                plan == null ? null : plan.getName(),
                sub.getStatus(),
                sub.getBillingCycle(),
                sub.getSeats(),
                sub.getStartedAt(),
                sub.getTrialEndsAt(),
                sub.getCurrentPeriodEnd(),
                sub.getCancelledAt(),
                sub.isCancelAtPeriodEnd(),
                scheduledKey,
                sub.getScheduledSeats(),
                sub.getScheduledBillingCycle(),
                sub.getGraceEndsAt(),
                active,
                seatLimit,
                remaining,
                gatewayConfigured(),
                sub.getAssignmentSource());
    }

    @Override
    public List<TenantBillingPlanDTO> plans(String tenantId) {
        Subscription sub = requireSubscription(tenantId);
        long active = activeEmployees(tenantId);
        int seats = (int) Math.min(Integer.MAX_VALUE, Math.max(1, active));
        return planRepository.findAllByIsActiveTrueOrderBySortOrderAsc().stream()
                .map(plan -> new TenantBillingPlanDTO(
                        PlanServiceImpl.toDTO(plan),
                        quoteFor(sub, plan, seats, normalizeCycle(null, sub.getBillingCycle()), active)))
                .toList();
    }

    @Override
    public TenantBillingQuoteDTO quote(String tenantId, TenantBillingQuoteRequest request) {
        Subscription sub = requireSubscription(tenantId);
        Plan target = requireActivePlan(request == null ? null : request.planKey());
        int seats = request != null && request.seats() != null ? request.seats() : sub.getSeats();
        if (seats < 1) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "At least one seat is required.");
        }
        String cycle = normalizeCycle(request == null ? null : request.billingCycle(),
                sub.getBillingCycle());
        return quoteFor(sub, target, seats, cycle, activeEmployees(tenantId));
    }

    @Override
    @Transactional
    public TenantBillingChangeResultDTO change(String tenantId, TenantBillingChangeRequest request,
                                               String actorEmail, String actorRole) {
        if (request == null || request.planKey() == null || request.planKey().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "A plan key is required.");
        }
        Subscription sub = requireSubscription(tenantId);
        Plan target = requireActivePlan(request.planKey());
        int seats = request.seats() != null ? request.seats() : sub.getSeats();
        if (seats < 1) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "At least one seat is required.");
        }
        String cycle = normalizeCycle(request.billingCycle(), sub.getBillingCycle());
        TenantBillingQuoteDTO quote = quoteFor(sub, target, seats, cycle, activeEmployees(tenantId));
        if (quote.blockedReason() != null) {
            throw new BusinessException("SEAT_LIMIT", 422, quote.blockedReason());
        }
        Instant now = Instant.now(clock);

        // Same plan, seats and cycle: this is a resume (or a no-op), never a
        // new paid cycle. Re-applying would clear a live trial/grace or extend
        // the period without a settled payment.
        boolean sameSelection = target.getId().equals(sub.getPlanId())
                && quote.seats() == sub.getSeats()
                && cycle.equals(sub.getBillingCycle());
        if (sameSelection) {
            if (sub.isCancelAtPeriodEnd() || sub.getScheduledPlanId() != null) {
                sub.setCancelAtPeriodEnd(false);
                sub.setScheduledPlanId(null);
                sub.setScheduledSeats(null);
                sub.setScheduledBillingCycle(null);
                sub.setUpdatedAt(now);
                subscriptionRepository.save(sub);
                audit(tenantId, actorEmail, actorRole, "billing.resumed", "SUBSCRIPTION",
                        sub.getId(), "Pending cancellation/change cleared; the plan continues.");
                return new TenantBillingChangeResultDTO("APPLIED", summary(tenantId),
                        null, null, null, null, 0, "Your plan continues unchanged.");
            }
            return new TenantBillingChangeResultDTO("APPLIED", summary(tenantId),
                    null, null, null, null, 0, "Your plan is already up to date.");
        }

        if (quote.downgrade()) {
            sub.setScheduledPlanId(target.getId());
            sub.setScheduledSeats(quote.seats());
            sub.setScheduledBillingCycle(cycle);
            // A scheduled downgrade supersedes a cancel request.
            sub.setCancelAtPeriodEnd(false);
            sub.setUpdatedAt(now);
            subscriptionRepository.save(sub);
            audit(tenantId, actorEmail, actorRole, "billing.plan_scheduled", "SUBSCRIPTION",
                    sub.getId(), "Downgrade to " + target.getKey() + " scheduled at period end.");
            return new TenantBillingChangeResultDTO("SCHEDULED", summary(tenantId),
                    null, null, null, null, 0,
                    "Your plan will change to " + target.getName()
                            + " at the end of the current period.");
        }

        if (quote.duePaise() == 0) {
            applyPlan(sub, target, quote.seats(), cycle, now);
            subscriptionRepository.save(sub);
            audit(tenantId, actorEmail, actorRole, "billing.plan_changed", "SUBSCRIPTION",
                    sub.getId(), "Plan changed to " + target.getKey() + " with "
                            + quote.seats() + " seat(s) on " + cycle + " billing.");
            return new TenantBillingChangeResultDTO("APPLIED", summary(tenantId),
                    null, null, null, null, 0,
                    "Your plan is now " + target.getName() + ".");
        }

        if (!gatewayConfigured()) {
            throw new BusinessException("PAYMENTS_NOT_CONFIGURED", 503,
                    "Payments are not configured for this workspace.");
        }
        // One live link per subscription: an abandoned link must never be
        // payable after a newer change, or the tenant could be charged twice
        // and the older plan could overwrite the newer one at settlement.
        for (Payment pending : paymentRepository.findAllBySubscriptionIdAndStatus(
                sub.getId(), "PENDING")) {
            if (pending.getProviderLinkId() != null) {
                pending.setStatus("FAILED");
                pending.setFailureReason("Superseded by a newer billing change.");
                paymentRepository.save(pending);
            }
        }
        String reference = paymentReference(sub, now);
        RazorpayPaymentLinkDTO link = razorpayService.createPaymentLink(
                new CreatePaymentLinkRequestDTO(
                        quote.duePaise(), CURRENCY, reference,
                        "WorkZen HR plan change to " + target.getName(),
                        callbackUrl(tenantId),
                        Map.of(
                                "tenantId", tenantId,
                                "subscriptionId", sub.getId(),
                                "planKey", target.getKey(),
                                "seats", String.valueOf(quote.seats()),
                                "billingCycle", cycle),
                        now.plus(Duration.ofDays(1)).getEpochSecond()));

        Payment payment = new Payment();
        payment.setTenantId(tenantId);
        payment.setSubscriptionId(sub.getId());
        payment.setInvoiceNumber(newInvoiceNumber(tenantId, now));
        payment.setAmount(BigDecimal.valueOf(quote.duePaise(), 2));
        payment.setCurrency(CURRENCY);
        payment.setStatus("PENDING");
        payment.setMethod("RAZORPAY");
        payment.setProvider("razorpay");
        payment.setProviderLinkId(link.id());
        payment.setPendingPlanId(target.getId());
        payment.setPendingSeats(quote.seats());
        payment.setPendingBillingCycle(cycle);
        payment.setPeriodMonth(now.atZone(ZoneOffset.UTC).getMonthValue());
        payment.setPeriodYear(now.atZone(ZoneOffset.UTC).getYear());
        payment.setCreatedAt(now);
        Payment saved = paymentRepository.save(payment);

        audit(tenantId, actorEmail, actorRole, "billing.checkout_created", "PAYMENT",
                saved.getId(), "Payment link created for plan " + target.getKey()
                        + " (" + quote.duePaise() + " paise due).");
        return new TenantBillingChangeResultDTO("PAYMENT_REQUIRED", summary(tenantId),
                link.id(), link.shortUrl(), saved.getId(), saved.getInvoiceNumber(),
                quote.duePaise(),
                "Complete the payment on the Razorpay page; your plan changes only after "
                        + "the gateway confirms it.");
    }

    @Override
    @Transactional
    public TenantBillingSummaryDTO cancel(String tenantId, String actorEmail, String actorRole) {
        Subscription sub = requireSubscription(tenantId);
        Plan plan = planOf(sub);
        if (PlanPricingFacts.isFree(plan)) {
            throw new BusinessException("INVALID_STATE", 409,
                    "The free plan has nothing to cancel.");
        }
        Instant now = Instant.now(clock);
        sub.setCancelAtPeriodEnd(true);
        sub.setScheduledPlanId(null);
        sub.setScheduledSeats(null);
        sub.setScheduledBillingCycle(null);
        sub.setUpdatedAt(now);
        subscriptionRepository.save(sub);
        audit(tenantId, actorEmail, actorRole, "billing.cancelled", "SUBSCRIPTION",
                sub.getId(), "Cancellation requested: ends at period end, then Starter.");
        return summary(tenantId);
    }

    @Override
    @Transactional
    public TenantBillingSummaryDTO resume(String tenantId, String actorEmail, String actorRole) {
        Subscription sub = requireSubscription(tenantId);
        if (sub.isCancelAtPeriodEnd()) {
            sub.setCancelAtPeriodEnd(false);
            sub.setUpdatedAt(Instant.now(clock));
            subscriptionRepository.save(sub);
            audit(tenantId, actorEmail, actorRole, "billing.resumed", "SUBSCRIPTION",
                    sub.getId(), "Cancellation withdrawn; the plan continues.");
        }
        return summary(tenantId);
    }

    @Override
    public PaymentListResponseDTO invoices(String tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = pageSize < 1 ? 15 : Math.min(pageSize, MAX_PAGE_SIZE);
        // PaymentService owns invoice mapping; the tenant filter scopes rows.
        return paymentService.listPayments(
                new PaymentListQueryDTO(null, null, tenantId, safePage, safeSize));
    }

    @Override
    @Transactional
    public TenantBillingSummaryDTO confirm(String tenantId, TenantBillingConfirmRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Payment confirmation details are required.");
        }
        if (razorpayService == null) {
            throw new BusinessException("PAYMENTS_NOT_CONFIGURED", 503,
                    "Payments are not configured for this workspace.");
        }
        if (!razorpayService.verifyPaymentLinkSignature(
                request.paymentLinkId(), request.paymentLinkReferenceId(),
                request.paymentLinkStatus(), request.paymentId(), request.signature())) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                    "Payment signature could not be verified.");
        }
        Payment payment = paymentRepository.findFirstByProviderLinkId(request.paymentLinkId())
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404,
                        "Payment link not found."));
        if (!tenantId.equals(payment.getTenantId())) {
            throw new BusinessException("NOT_FOUND", 404, "Payment link not found.");
        }
        // Server-side gateway truth: never trust the browser's word that the
        // payment is captured or that the amount matches the invoice.
        RazorpayPaymentDTO gateway = razorpayService.fetchPayment(request.paymentId());
        boolean captured = gateway.captured() || "captured".equalsIgnoreCase(gateway.status());
        if (!captured) {
            throw new BusinessException("INVALID_STATE", 409,
                    "The payment is not captured yet; retry after the gateway confirms it.");
        }
        long expected = payment.getAmount() == null
                ? 0 : payment.getAmount().movePointRight(2).longValueExact();
        if (gateway.amount() != expected) {
            paymentRepository.markPendingPaymentFailed(payment.getId(),
                    "Gateway amount " + gateway.amount() + " paise does not match invoice "
                            + expected + " paise.");
            throw new BusinessException("AMOUNT_MISMATCH", 409,
                    "The paid amount does not match the invoice.");
        }
        if (subscriptionService == null
                || !subscriptionService.settleVerifiedRenewal(
                        request.paymentLinkId(), request.paymentId(), gateway.amount())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "This payment could not be settled; it may already have been processed.");
        }
        return summary(tenantId);
    }

    // ------------------------------------------------------------------
    // Pricing / quoting
    // ------------------------------------------------------------------

    private TenantBillingQuoteDTO quoteFor(Subscription sub, Plan target, int seats,
                                           String cycle, long activeEmployees) {
        int effectiveSeats = Math.max(1, seats);
        String blocked = blockedReason(target, effectiveSeats, activeEmployees);
        PriceOutcomeDTO targetOutcome = priceOutcome(target, cycle, effectiveSeats);
        long list = targetOutcome.ok() ? targetOutcome.amountPaise() : 0;
        if (!targetOutcome.ok() && blocked == null) {
            blocked = targetOutcome.message();
        }

        Plan currentPlan = planOf(sub);
        long currentPrice = 0;
        if (currentPlan != null) {
            PriceOutcomeDTO current = priceOutcome(
                    currentPlan, sub.getBillingCycle(), Math.max(1, sub.getSeats()));
            if (current.ok()) {
                currentPrice = current.amountPaise();
            }
        }

        boolean noChange = target.getId().equals(sub.getPlanId())
                && effectiveSeats == sub.getSeats()
                && cycle.equals(sub.getBillingCycle());
        boolean creditEligible = "ACTIVE".equals(sub.getStatus())
                && !PlanPricingFacts.isFree(currentPlan);
        long credit = creditEligible
                ? BillingProrationCalculator.remainingCreditPaise(
                        currentPrice, sub.getCurrentPeriodEnd(), Instant.now(clock),
                        sub.getBillingCycle())
                : 0;
        long due = noChange ? 0 : Math.max(0, list - credit);
        boolean downgrade = !noChange && list < currentPrice;

        return new TenantBillingQuoteDTO(
                target.getKey(), target.getName(), cycle, effectiveSeats,
                list, credit, due, CURRENCY, downgrade, blocked);
    }

    private String blockedReason(Plan plan, int seats, long activeEmployees) {
        int maxSeats = plan.getMaxSeats() > 0 ? plan.getMaxSeats() : Integer.MAX_VALUE;
        int maxEmployees = plan.getMaxEmployees() > 0
                ? plan.getMaxEmployees() : Integer.MAX_VALUE;
        int cap = Math.min(maxSeats, maxEmployees);
        if (activeEmployees > cap) {
            return "Your workspace has " + activeEmployees + " active employees; "
                    + plan.getName() + " allows " + cap + ".";
        }
        if (seats > maxSeats) {
            return plan.getName() + " allows up to " + maxSeats + " seats.";
        }
        if (!PlanPricingFacts.isFree(plan) && seats < activeEmployees) {
            return "Seats cannot be below your " + activeEmployees + " active employees.";
        }
        return null;
    }

    /** Pure pricing from the live plan config (never a client amount). */
    private PriceOutcomeDTO priceOutcome(Plan plan, String cycle, int seats) {
        PlanConfigDTO config = planConfigService.planConfigOf(plan);
        PlanPricingDTO pricing = new PlanPricingDTO(
                config.pricingModel(),
                config.perSeatMonthlyPaise(),
                config.perSeatYearlyPaise(),
                config.includedSeats(),
                config.maxSeats(),
                config.annualPolicy(),
                config.tiers());
        return "YEARLY".equals(cycle)
                ? pricingService.yearlyPrice(pricing, seats)
                : pricingService.monthlyPrice(pricing, seats);
    }

    private void applyPlan(Subscription sub, Plan plan, int seats, String cycle, Instant now) {
        sub.setPlanId(plan.getId());
        sub.setSeats(seats);
        sub.setBillingCycle(cycle);
        sub.setStatus("ACTIVE");
        sub.setAssignmentSource(null);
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
        sub.setCurrentPeriodEnd(PlanPricingFacts.isFree(plan)
                ? now.plus(Duration.ofDays(PERPETUAL_DAYS))
                : SubscriptionPeriodCalculator.nextPeriodEnd(now, cycle, now));
        sub.setUpdatedAt(now);
        // Freeze the new terms so seat enforcement/modules stop reading the old plan.
        if (snapshotWriter != null) {
            snapshotWriter.writeMigrationSnapshot(sub, plan, now);
        }
    }

    // ------------------------------------------------------------------
    // Lookups / helpers
    // ------------------------------------------------------------------

    private Subscription requireSubscription(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException(ErrorCodes.UNAUTHORIZED, 401,
                    "Please sign in to continue.");
        }
        return subscriptionRepository.findByTenantId(tenantId)
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404,
                        "No subscription exists for this workspace."));
    }

    private Plan planOf(Subscription sub) {
        return sub.getPlanId() == null
                ? null : planRepository.findById(sub.getPlanId()).orElse(null);
    }

    private Plan requireActivePlan(String planKey) {
        if (planKey == null || planKey.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "A plan key is required.");
        }
        return planRepository.findByKey(planKey.trim().toLowerCase(Locale.ROOT))
                .filter(Plan::isActive)
                .orElseThrow(() -> new BusinessException(
                        "PLAN_NOT_FOUND", 404, "The selected plan is not available."));
    }

    private long activeEmployees(String tenantId) {
        return employeeDirectoryPort == null
                ? 0 : employeeDirectoryPort.countActiveEmployees(tenantId);
    }

    private Integer seatLimit(String tenantId) {
        return seatEnforcementService == null
                ? null : seatEnforcementService.effectiveSeatLimit(tenantId);
    }

    private boolean gatewayConfigured() {
        return razorpayService != null && razorpayService.razorpayConfigured();
    }

    private static String normalizeCycle(String requested, String fallback) {
        String value = requested == null || requested.isBlank() ? fallback : requested;
        return value != null && "YEARLY".equalsIgnoreCase(value.trim()) ? "YEARLY" : "MONTHLY";
    }

    /** Gateway redirect target: the tenant's own Billing page on its subdomain. */
    private String callbackUrl(String tenantId) {
        if (tenantDirectoryPort == null || tenantSuffix.isEmpty()) {
            return null;
        }
        TenantDirectoryEntry tenant = tenantDirectoryPort.findById(tenantId).orElse(null);
        if (tenant == null || tenant.slug() == null || tenant.slug().isBlank()) {
            return null;
        }
        return "https://" + tenant.slug().trim().toLowerCase(Locale.ROOT)
                + "." + tenantSuffix + "/app/billing";
    }

    /** Razorpay reference id (max 40 chars), unique per checkout attempt. */
    private String paymentReference(Subscription sub, Instant now) {
        String id = sub.getId() == null ? "unknown" : sub.getId().replaceAll("[^A-Za-z0-9]", "");
        if (id.length() > 8) {
            id = id.substring(0, 8);
        }
        return "upgrade_" + id + "_" + now.getEpochSecond();
    }

    private static String newInvoiceNumber(String tenantId, Instant now) {
        String tenant = tenantId == null ? "TENANT" : tenantId.replaceAll("[^A-Za-z0-9]", "");
        if (tenant.length() > 8) {
            tenant = tenant.substring(0, 8);
        }
        String day = LocalDate.ofInstant(now, ZoneOffset.UTC).toString().replace("-", "");
        return "INV-" + day + "-" + tenant.toUpperCase(Locale.ROOT) + "-"
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private void audit(String tenantId, String actorEmail, String actorRole, String action,
                       String entityType, String entityId, String summary) {
        if (tenantAuditPort == null) {
            return;
        }
        tenantAuditPort.write(tenantId, actorEmail, actorRole, action, entityType,
                entityId, summary, null);
    }
}
