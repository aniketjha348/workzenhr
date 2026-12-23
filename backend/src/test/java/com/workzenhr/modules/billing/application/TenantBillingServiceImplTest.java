package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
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
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Tenant self-serve billing: server-side quotes, proration credit, scheduled
 * downgrades with cap blocks, hosted payment-link handoff, tenant-scoped
 * invoices and verified-only settlement.
 */
class TenantBillingServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");
    private static final String TENANT = "tenant-1";

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private PaymentRepository paymentRepository;
    private PlanConfigService planConfigService;
    private SeatEnforcementService seatEnforcementService;
    private EmployeeDirectoryPort employeeDirectoryPort;
    private TenantDirectoryPort tenantDirectoryPort;
    private RazorpayService razorpayService;
    private SubscriptionService subscriptionService;
    private PaymentService paymentService;
    private SubscriptionSnapshotWriter snapshotWriter;
    private TenantAuditPort auditPort;
    private TenantBillingServiceImpl service;
    private Subscription subscription;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        planRepository = mock(PlanRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        planConfigService = mock(PlanConfigService.class);
        seatEnforcementService = mock(SeatEnforcementService.class);
        employeeDirectoryPort = mock(EmployeeDirectoryPort.class);
        tenantDirectoryPort = mock(TenantDirectoryPort.class);
        razorpayService = mock(RazorpayService.class);
        subscriptionService = mock(SubscriptionService.class);
        paymentService = mock(PaymentService.class);
        snapshotWriter = mock(SubscriptionSnapshotWriter.class);
        auditPort = mock(TenantAuditPort.class);

        when(planConfigService.planConfigOf(any(Plan.class))).thenAnswer(invocation -> {
            Plan plan = invocation.getArgument(0);
            return new PlanConfigDTO(
                    "FIXED_PER_SEAT", plan.getPerSeatMonthlyPaise(), plan.getPerSeatYearlyPaise(),
                    plan.getIncludedSeats(), plan.getMaxSeats(), plan.getAnnualPolicy(), List.of());
        });
        when(subscriptionRepository.save(any(Subscription.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(invocation -> {
                    Payment payment = invocation.getArgument(0);
                    payment.setId("pay-row-1");
                    return payment;
                });
        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(5L);
        when(tenantDirectoryPort.findById(TENANT)).thenReturn(Optional.of(
                new TenantDirectoryEntry(TENANT, "Acme", "acme", "AC", "#2563EB", "ACTIVE")));

        subscription = subscription("plan-pro", "ACTIVE", "MONTHLY", 10,
                NOW.plusSeconds(15 * 86_400));
        when(subscriptionRepository.findByTenantId(TENANT)).thenReturn(Optional.of(subscription));

        service = new TenantBillingServiceImpl(
                subscriptionRepository, planRepository, paymentRepository, planConfigService,
                new PricingServiceImpl(), seatEnforcementService, employeeDirectoryPort,
                tenantDirectoryPort, razorpayService, subscriptionService, paymentService,
                snapshotWriter, Clock.fixed(NOW, ZoneOffset.UTC), "workzenhr.in");
        service.setTenantAuditPort(auditPort);
    }

    private static Plan plan(String id, String key, String name, int monthlyPaise,
                             int yearlyPaise, int maxSeats, int maxEmployees) {
        Plan plan = new Plan();
        plan.setId(id);
        plan.setKey(key);
        plan.setName(name);
        plan.setDescription(name + " plan");
        plan.setFeatures("[]");
        plan.setModules(null);
        plan.setTiersJson("[]");
        plan.setPricingModel("FIXED_PER_SEAT");
        plan.setPerSeatMonthlyPaise(monthlyPaise);
        plan.setPerSeatYearlyPaise(yearlyPaise);
        plan.setPriceMonthly(monthlyPaise / 100);
        plan.setPriceYearly(yearlyPaise / 100);
        plan.setIncludedSeats(0);
        plan.setMaxSeats(maxSeats);
        plan.setMaxEmployees(maxEmployees);
        plan.setAnnualPolicy("TWELVE_MONTHS");
        plan.setActive(true);
        plan.setVersion(1);
        return plan;
    }

    private static Subscription subscription(String planId, String status, String cycle,
                                             int seats, Instant periodEnd) {
        Subscription sub = new Subscription();
        sub.setId("sub-1");
        sub.setTenantId(TENANT);
        sub.setPlanId(planId);
        sub.setStatus(status);
        sub.setBillingCycle(cycle);
        sub.setSeats(seats);
        sub.setStartedAt(NOW.minusSeconds(15 * 86_400));
        sub.setCurrentPeriodEnd(periodEnd);
        sub.setCreatedAt(NOW.minusSeconds(15 * 86_400));
        sub.setUpdatedAt(NOW.minusSeconds(86_400));
        return sub;
    }

    private void stubPlans(Plan... plans) {
        for (Plan plan : plans) {
            when(planRepository.findById(plan.getId())).thenReturn(Optional.of(plan));
            when(planRepository.findByKey(plan.getKey())).thenReturn(Optional.of(plan));
        }
    }

    @Test
    void summaryIncludesPlanUsageSchedulingAndManualAssignment() {
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        Plan starter = plan("plan-starter", "starter", "Starter", 0, 0, 10, 10);
        stubPlans(pro, starter);
        subscription.setCancelAtPeriodEnd(true);
        subscription.setScheduledPlanId("plan-starter");
        subscription.setScheduledSeats(8);
        subscription.setScheduledBillingCycle("MONTHLY");
        subscription.setAssignmentSource("MANUAL");
        when(seatEnforcementService.effectiveSeatLimit(TENANT)).thenReturn(25);
        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(12L);

        TenantBillingSummaryDTO summary = service.summary(TENANT);

        assertThat(summary.planKey()).isEqualTo("professional");
        assertThat(summary.activeEmployees()).isEqualTo(12);
        assertThat(summary.seatLimit()).isEqualTo(25);
        assertThat(summary.remainingSeats()).isEqualTo(13);
        assertThat(summary.cancelAtPeriodEnd()).isTrue();
        assertThat(summary.scheduledPlanKey()).isEqualTo("starter");
        assertThat(summary.scheduledSeats()).isEqualTo(8);
        assertThat(summary.assignmentSource()).isEqualTo("MANUAL");
    }

    @Test
    void quoteCreditsTheUnusedHalfOfAnActivePaidCycle() {
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        Plan business = plan("plan-biz", "business", "Business", 20_000, 200_000, 500, 500);
        stubPlans(pro, business);
        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(10L);

        TenantBillingQuoteDTO quote = service.quote(TENANT,
                new TenantBillingQuoteRequest("business", 10, "MONTHLY"));

        // Current: 10 seats x 10000 = 100000 paise; half the period remains.
        assertThat(quote.creditPaise()).isEqualTo(50_000);
        assertThat(quote.listAmountPaise()).isEqualTo(200_000);
        assertThat(quote.duePaise()).isEqualTo(150_000);
        assertThat(quote.downgrade()).isFalse();
        assertThat(quote.blockedReason()).isNull();
    }

    @Test
    void quoteBlocksWhenTheWorkspaceExceedsTheTargetCap() {
        Plan starter = plan("plan-starter", "starter", "Starter", 0, 0, 10, 10);
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        stubPlans(starter, pro);
        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(12L);

        TenantBillingQuoteDTO quote = service.quote(TENANT,
                new TenantBillingQuoteRequest("starter", 10, "MONTHLY"));

        assertThat(quote.blockedReason()).contains("12 active employees").contains("10");
        assertThat(quote.downgrade()).isTrue();
    }

    @Test
    void upgradeCreatesHostedPaymentLinkAndPendingInvoice() {
        Plan starter = plan("plan-starter", "starter", "Starter", 0, 0, 10, 10);
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        stubPlans(starter, pro);
        subscription.setPlanId("plan-starter");
        subscription.setCurrentPeriodEnd(NOW.plusSeconds(3000 * 86_400));
        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(12L);
        when(razorpayService.razorpayConfigured()).thenReturn(true);
        when(razorpayService.createPaymentLink(any(CreatePaymentLinkRequestDTO.class)))
                .thenReturn(new RazorpayPaymentLinkDTO(
                        "plink_1", "https://rzp.io/i/abc", "created", 120_000, "upgrade_1"));

        TenantBillingChangeResultDTO result = service.change(TENANT,
                new TenantBillingChangeRequest("professional", 12, "MONTHLY"),
                "owner@acme.test", "OWNER");

        assertThat(result.mode()).isEqualTo("PAYMENT_REQUIRED");
        assertThat(result.checkoutUrl()).isEqualTo("https://rzp.io/i/abc");
        assertThat(result.amountPaise()).isEqualTo(120_000);
        ArgumentCaptor<CreatePaymentLinkRequestDTO> link =
                ArgumentCaptor.forClass(CreatePaymentLinkRequestDTO.class);
        verify(razorpayService).createPaymentLink(link.capture());
        assertThat(link.getValue().amountPaise()).isEqualTo(120_000);
        assertThat(link.getValue().callbackUrl()).isEqualTo("https://acme.workzenhr.in/app/billing");
        assertThat(link.getValue().notes()).containsEntry("planKey", "professional");

        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(saved.capture());
        assertThat(saved.getValue().getProviderLinkId()).isEqualTo("plink_1");
        assertThat(saved.getValue().getPendingPlanId()).isEqualTo("plan-pro");
        assertThat(saved.getValue().getPendingSeats()).isEqualTo(12);
        assertThat(saved.getValue().getPendingBillingCycle()).isEqualTo("MONTHLY");
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("1200.00");
        assertThat(saved.getValue().getStatus()).isEqualTo("PENDING");
        verify(auditPort).write(eq(TENANT), eq("owner@acme.test"), eq("OWNER"),
                eq("billing.checkout_created"), eq("PAYMENT"), eq("pay-row-1"), any(), any());
    }

    @Test
    void downgradeIsScheduledButOverCapDowngradeIsRejected() {
        Plan starter = plan("plan-starter", "starter", "Starter", 0, 0, 10, 10);
        Plan business = plan("plan-biz", "business", "Business", 20_000, 200_000, 500, 500);
        stubPlans(starter, business);
        subscription.setPlanId("plan-biz");
        subscription.setSeats(50);
        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(5L);

        TenantBillingChangeResultDTO result = service.change(TENANT,
                new TenantBillingChangeRequest("starter", 10, "MONTHLY"),
                "owner@acme.test", "OWNER");

        assertThat(result.mode()).isEqualTo("SCHEDULED");
        assertThat(subscription.getScheduledPlanId()).isEqualTo("plan-starter");
        assertThat(subscription.getScheduledSeats()).isEqualTo(10);

        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(12L);
        assertThatThrownBy(() -> service.change(TENANT,
                new TenantBillingChangeRequest("starter", 10, "MONTHLY"),
                "owner@acme.test", "OWNER"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo("SEAT_LIMIT"));
    }

    @Test
    void fullyCreditedChangeAppliesImmediatelyAndClearsCancellation() {
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        Plan business = plan("plan-biz", "business", "Business", 20_000, 200_000, 500, 500);
        stubPlans(pro, business);
        subscription.setCurrentPeriodEnd(NOW.plusSeconds(30 * 86_400));
        subscription.setCancelAtPeriodEnd(true);

        // 10 seats x 10000 = 100000 credit; 5 Business seats x 20000 = 100000 due 0.
        TenantBillingChangeResultDTO result = service.change(TENANT,
                new TenantBillingChangeRequest("business", 5, "MONTHLY"),
                "owner@acme.test", "OWNER");

        assertThat(result.mode()).isEqualTo("APPLIED");
        assertThat(subscription.isCancelAtPeriodEnd()).isFalse();
        assertThat(subscription.getPlanId()).isEqualTo("plan-biz");
        verify(paymentRepository, never()).save(any());
        // Terms migration is frozen so seat enforcement/modules see the new plan.
        verify(snapshotWriter).writeMigrationSnapshot(subscription, business, NOW);
    }

    @Test
    void cancelRejectsTheFreePlanAndSchedulesPaidCancellation() {
        Plan starter = plan("plan-starter", "starter", "Starter", 0, 0, 10, 10);
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        stubPlans(starter, pro);
        subscription.setPlanId("plan-starter");

        assertThatThrownBy(() -> service.cancel(TENANT, "owner@acme.test", "OWNER"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(409));

        subscription.setPlanId("plan-pro");
        subscription.setScheduledPlanId("plan-starter");
        service.cancel(TENANT, "owner@acme.test", "OWNER");

        assertThat(subscription.isCancelAtPeriodEnd()).isTrue();
        assertThat(subscription.getScheduledPlanId()).isNull();
        verify(subscriptionRepository).save(subscription);
    }

    @Test
    void invoicesAreDelegatedWithTheTenantFilter() {
        service.invoices(TENANT, 2, 15);

        ArgumentCaptor<PaymentListQueryDTO> query =
                ArgumentCaptor.forClass(PaymentListQueryDTO.class);
        verify(paymentService).listPayments(query.capture());
        assertThat(query.getValue().tenantId()).isEqualTo(TENANT);
        assertThat(query.getValue().page()).isEqualTo(2);
        assertThat(query.getValue().pageSize()).isEqualTo(15);
    }

    @Test
    void confirmRejectsABadSignatureAndSettlesAValidCapturedPayment() {
        Payment invoice = new Payment();
        invoice.setId("pay-row-1");
        invoice.setTenantId(TENANT);
        invoice.setSubscriptionId("sub-1");
        invoice.setAmount(new BigDecimal("1200.00"));
        invoice.setStatus("PENDING");
        invoice.setProviderLinkId("plink_1");
        when(paymentRepository.findFirstByProviderLinkId("plink_1"))
                .thenReturn(Optional.of(invoice));
        when(razorpayService.verifyPaymentLinkSignature(
                "plink_1", "upgrade_1", "paid", "pay_1", "bad")).thenReturn(false);

        TenantBillingConfirmRequest bad = new TenantBillingConfirmRequest(
                "plink_1", "upgrade_1", "paid", "pay_1", "bad");
        assertThatThrownBy(() -> service.confirm(TENANT, bad))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(401));
        verify(razorpayService, never()).fetchPayment(any());

        when(razorpayService.verifyPaymentLinkSignature(
                "plink_1", "upgrade_1", "paid", "pay_1", "sig")).thenReturn(true);
        when(razorpayService.fetchPayment("pay_1")).thenReturn(
                new RazorpayPaymentDTO("pay_1", null, 120_000, "INR", "captured", true));
        when(subscriptionService.settleVerifiedRenewal("plink_1", "pay_1", 120_000))
                .thenReturn(true);

        TenantBillingSummaryDTO summary = service.confirm(TENANT,
                new TenantBillingConfirmRequest("plink_1", "upgrade_1", "paid", "pay_1", "sig"));

        assertThat(summary.subscriptionId()).isEqualTo("sub-1");
        verify(subscriptionService).settleVerifiedRenewal("plink_1", "pay_1", 120_000);
    }

    @Test
    void confirmRejectsAnAmountMismatchAndMarksTheInvoiceFailed() {
        Payment invoice = new Payment();
        invoice.setId("pay-row-1");
        invoice.setTenantId(TENANT);
        invoice.setAmount(new BigDecimal("1200.00"));
        invoice.setStatus("PENDING");
        invoice.setProviderLinkId("plink_1");
        when(paymentRepository.findFirstByProviderLinkId("plink_1"))
                .thenReturn(Optional.of(invoice));
        when(razorpayService.verifyPaymentLinkSignature(
                "plink_1", "upgrade_1", "paid", "pay_1", "sig")).thenReturn(true);
        when(razorpayService.fetchPayment("pay_1")).thenReturn(
                new RazorpayPaymentDTO("pay_1", null, 100, "INR", "captured", true));

        assertThatThrownBy(() -> service.confirm(TENANT,
                new TenantBillingConfirmRequest("plink_1", "upgrade_1", "paid", "pay_1", "sig")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo("AMOUNT_MISMATCH"));
        verify(paymentRepository).markPendingPaymentFailed(eq("pay-row-1"), any());
        verify(subscriptionService, never()).settleVerifiedRenewal(any(), any(), anyLong());
    }

    @Test
    void cancelledTrialSamePlanChangeOnlyResumes() {
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        stubPlans(pro);
        subscription.setStatus("TRIAL");
        subscription.setCancelAtPeriodEnd(true);
        subscription.setTrialEndsAt(NOW.plusSeconds(5 * 86_400));
        subscription.setCurrentPeriodEnd(NOW.plusSeconds(10 * 86_400));
        Instant periodEnd = subscription.getCurrentPeriodEnd();
        Instant trialEnd = subscription.getTrialEndsAt();

        TenantBillingChangeResultDTO result = service.change(TENANT,
                new TenantBillingChangeRequest("professional", 10, "MONTHLY"),
                "owner@acme.test", "OWNER");

        assertThat(result.mode()).isEqualTo("APPLIED");
        assertThat(subscription.getStatus()).isEqualTo("TRIAL");
        assertThat(subscription.getTrialEndsAt()).isEqualTo(trialEnd);
        assertThat(subscription.getCurrentPeriodEnd()).isEqualTo(periodEnd);
        assertThat(subscription.isCancelAtPeriodEnd()).isFalse();
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void newChangeSupersedesAnExistingPendingLink() {
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        Plan business = plan("plan-biz", "business", "Business", 20_000, 200_000, 500, 500);
        stubPlans(pro, business);
        when(employeeDirectoryPort.countActiveEmployees(TENANT)).thenReturn(10L);
        when(razorpayService.razorpayConfigured()).thenReturn(true);
        when(razorpayService.createPaymentLink(any(CreatePaymentLinkRequestDTO.class)))
                .thenReturn(new RazorpayPaymentLinkDTO(
                        "plink_new", "https://rzp.io/i/new", "created", 100_000, "upgrade_2"));
        Payment old = new Payment();
        old.setId("pay-old");
        old.setTenantId(TENANT);
        old.setSubscriptionId("sub-1");
        old.setStatus("PENDING");
        old.setProviderLinkId("plink_old");
        when(paymentRepository.findAllBySubscriptionIdAndStatus("sub-1", "PENDING"))
                .thenReturn(List.of(old));

        service.change(TENANT, new TenantBillingChangeRequest("business", 10, "MONTHLY"),
                "owner@acme.test", "OWNER");

        // The abandoned link can never settle: its invoice is no longer PENDING.
        assertThat(old.getStatus()).isEqualTo("FAILED");
        assertThat(old.getFailureReason()).contains("Superseded");
        verify(paymentRepository).save(old);
    }

    @Test
    void quoteRejectsNonPositiveSeats() {
        Plan pro = plan("plan-pro", "professional", "Professional", 10_000, 100_000, 100, 100);
        stubPlans(pro);

        assertThatThrownBy(() -> service.quote(TENANT,
                new TenantBillingQuoteRequest("professional", 0, "MONTHLY")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    assertThat(((BusinessException) e).errorCode()).isEqualTo("VALIDATION_FAILED");
                    assertThat(((BusinessException) e).status()).isEqualTo(422);
                });
    }
}
