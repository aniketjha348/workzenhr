package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.billing.calculators.SubscriptionPeriodCalculator;
import com.workzenhr.modules.billing.domain.Payment;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.domain.Subscription;
import com.workzenhr.modules.billing.domain.SubscriptionSnapshot;
import com.workzenhr.modules.billing.infrastructure.PaymentRepository;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionRepository;
import com.workzenhr.modules.billing.infrastructure.SubscriptionSnapshotRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * BILL-01 verified renewal: server-priced orders, signature + gateway
 * verification before settlement, and exactly-once period extension shared by
 * checkout confirmation and the webhook.
 */
class VerifiedRenewalTest {

    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    private SubscriptionRepository subscriptionRepository;
    private PlanRepository planRepository;
    private PaymentRepository paymentRepository;
    private SubscriptionSnapshotRepository snapshotRepository;
    private PlanConfigService planConfigService;
    private RazorpayService razorpayService;
    private SubscriptionServiceImpl service;

    @BeforeEach
    void setUp() {
        subscriptionRepository = mock(SubscriptionRepository.class);
        planRepository = mock(PlanRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        snapshotRepository = mock(SubscriptionSnapshotRepository.class);
        planConfigService = mock(PlanConfigService.class);
        razorpayService = mock(RazorpayService.class);
        service = new SubscriptionServiceImpl(subscriptionRepository, planRepository,
                snapshotRepository, planConfigService,
                Clock.fixed(NOW, ZoneOffset.UTC));
        service.setPaymentRepository(paymentRepository);
        service.setRazorpayService(razorpayService);
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static Plan plan(String id, int monthlyPaise, int yearlyPaise) {
        Plan plan = new Plan();
        plan.setId(id);
        plan.setKey("pro");
        plan.setName("Pro");
        plan.setPriceMonthly(monthlyPaise / 100);
        plan.setPriceYearly(yearlyPaise / 100);
        plan.setPerSeatMonthlyPaise(monthlyPaise);
        plan.setPerSeatYearlyPaise(yearlyPaise);
        plan.setIncludedSeats(0);
        plan.setMaxSeats(100);
        plan.setActive(true);
        return plan;
    }

    private static Subscription subscription(String status, String cycle, int seats,
                                            Instant periodEnd) {
        Subscription sub = new Subscription();
        sub.setId("sub-1");
        sub.setTenantId("tenant-1");
        sub.setPlanId("plan-1");
        sub.setStatus(status);
        sub.setBillingCycle(cycle);
        sub.setSeats(seats);
        sub.setCurrentPeriodEnd(periodEnd);
        return sub;
    }

    private static Payment pendingPayment(String amountRupees) {
        Payment payment = new Payment();
        payment.setId("pay-row-1");
        payment.setTenantId("tenant-1");
        payment.setSubscriptionId("sub-1");
        payment.setInvoiceNumber("INV-1");
        payment.setAmount(new BigDecimal(amountRupees));
        payment.setCurrency("INR");
        payment.setStatus("PENDING");
        payment.setMethod("RAZORPAY");
        payment.setProvider("razorpay");
        payment.setProviderOrderId("order-1");
        payment.setPeriodMonth(12);
        payment.setPeriodYear(2026);
        payment.setCreatedAt(NOW);
        return payment;
    }

    // ------------------------------------------------------- order creation

    @Test
    void createsServerPricedMonthlyOrderAndPendingInvoice() {
        Subscription sub = subscription("ACTIVE", "MONTHLY", 10, NOW.plusSeconds(86_400));
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan("plan-1", 14_900, 149_000)));
        when(razorpayService.createOrder(any(CreateRazorpayOrderRequestDTO.class)))
                .thenReturn(new RazorpayOrderDTO("order-1", 149_000, "INR", "created", "renewal_sub-1"));
        when(razorpayService.publicKeyId()).thenReturn("rzp_test_key");

        RenewalOrderDTO order = service.createRenewalOrder("sub-1");

        ArgumentCaptor<CreateRazorpayOrderRequestDTO> captor =
                ArgumentCaptor.forClass(CreateRazorpayOrderRequestDTO.class);
        verify(razorpayService).createOrder(captor.capture());
        // 10 seats x 14900 paise: priced only from the plan row.
        assertThat(captor.getValue().amountPaise()).isEqualTo(149_000);
        assertThat(captor.getValue().notes()).containsEntry("subscriptionId", "sub-1");
        assertThat(order.orderId()).isEqualTo("order-1");
        assertThat(order.amountPaise()).isEqualTo(149_000);
        assertThat(order.keyId()).isEqualTo("rzp_test_key");

        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("PENDING");
        assertThat(saved.getValue().getProviderOrderId()).isEqualTo("order-1");
        assertThat(saved.getValue().getSubscriptionId()).isEqualTo("sub-1");
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("1490.00");
    }

    @Test
    void yearlyCyclePricesWithTheYearlyPerSeatRate() {
        Subscription sub = subscription("ACTIVE", "YEARLY", 2, NOW.plusSeconds(86_400));
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan("plan-1", 14_900, 149_000)));
        when(razorpayService.createOrder(any(CreateRazorpayOrderRequestDTO.class)))
                .thenReturn(new RazorpayOrderDTO("order-1", 298_000, "INR", "created", "r"));
        when(razorpayService.publicKeyId()).thenReturn("key");

        RenewalOrderDTO order = service.createRenewalOrder("sub-1");

        assertThat(order.amountPaise()).isEqualTo(298_000);
    }

    @Test
    void freePlanAndCancelledSubscriptionAreRejectedBeforeCreatingAnOrder() {
        when(subscriptionRepository.findById("sub-1"))
                .thenReturn(Optional.of(subscription("ACTIVE", "MONTHLY", 1, NOW)));
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan("plan-1", 0, 0)));
        assertThatThrownBy(() -> service.createRenewalOrder("sub-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo("FREE_PLAN"));

        Subscription cancelled = subscription("CANCELLED", "MONTHLY", 1, NOW);
        when(subscriptionRepository.findById("sub-2")).thenReturn(Optional.of(cancelled));
        assertThatThrownBy(() -> service.createRenewalOrder("sub-2"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(409));
        verify(razorpayService, never()).createOrder(any());
    }

    @Test
    void unconfiguredGatewayKeepsOrderCreationFailClosed() {
        SubscriptionServiceImpl unconfigured = new SubscriptionServiceImpl(
                subscriptionRepository, planRepository, mock(SubscriptionSnapshotRepository.class),
                mock(PlanConfigService.class), Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> unconfigured.createRenewalOrder("sub-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    assertThat(((BusinessException) e).errorCode()).isEqualTo("PAYMENTS_NOT_CONFIGURED");
                    assertThat(((BusinessException) e).status()).isEqualTo(503);
                });
    }

    // ---------------------------------------------------------- confirmation

    @Test
    void confirmationRejectsAnInvalidSignatureBeforeAnySettlement() {
        stubConfirmLookup();
        when(razorpayService.verifyPaymentSignature("order-1", "pay-1", "bad")).thenReturn(false);

        assertThatThrownBy(() -> service.confirmRenewal("sub-1",
                new ConfirmRenewalRequest("order-1", "pay-1", "bad")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(401));
        verify(paymentRepository, never()).claimVerifiedPayment(any(), any(), any());
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void confirmationRejectsUncapturedOrMismatchedGatewayPayments() {
        stubConfirmLookup();
        when(razorpayService.verifyPaymentSignature("order-1", "pay-1", "sig")).thenReturn(true);
        when(razorpayService.fetchPayment("pay-1")).thenReturn(
                new RazorpayPaymentDTO("pay-1", "order-1", 149_000, "INR", "authorized", false));

        assertThatThrownBy(() -> service.confirmRenewal("sub-1",
                new ConfirmRenewalRequest("order-1", "pay-1", "sig")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(409));
        verify(paymentRepository, never()).claimVerifiedPayment(any(), any(), any());

        when(razorpayService.fetchPayment("pay-1")).thenReturn(
                new RazorpayPaymentDTO("pay-1", "order-1", 100, "INR", "captured", true));
        assertThatThrownBy(() -> service.confirmRenewal("sub-1",
                new ConfirmRenewalRequest("order-1", "pay-1", "sig")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo("AMOUNT_MISMATCH"));
        verify(paymentRepository).markPendingPaymentFailed(eq("pay-row-1"), any());
    }

    @Test
    void confirmationSettlesOnceAndExtendsThePeriod() {
        Subscription sub = stubConfirmLookup();
        when(razorpayService.verifyPaymentSignature("order-1", "pay-1", "sig")).thenReturn(true);
        when(razorpayService.fetchPayment("pay-1")).thenReturn(
                new RazorpayPaymentDTO("pay-1", "order-1", 149_000, "INR", "captured", true));
        when(paymentRepository.claimVerifiedPayment(eq("pay-row-1"), eq("pay-1"), any())).thenReturn(1);
        when(paymentRepository.findFirstByProviderPaymentId("pay-1"))
                .thenReturn(Optional.of(pendingPayment("1490.00")));
        Instant expectedEnd = SubscriptionPeriodCalculator.nextPeriodEnd(
                sub.getCurrentPeriodEnd(), "MONTHLY", NOW);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));

        RenewSubscriptionResultDTO result = service.confirmRenewal("sub-1",
                new ConfirmRenewalRequest("order-1", "pay-1", "sig"));

        assertThat(sub.getCurrentPeriodEnd()).isEqualTo(expectedEnd);
        assertThat(sub.getStatus()).isEqualTo("ACTIVE");
        verify(subscriptionRepository).save(sub);
        assertThat(result.subscription().id()).isEqualTo("sub-1");
        assertThat(result.payment().invoiceNumber()).isEqualTo("INV-1");
    }

    @Test
    void paymentLinkSettlementAppliesThePendingPlanChangeOnce() {
        Subscription sub = subscription("PAST_DUE", "MONTHLY", 10, NOW.plusSeconds(86_400));
        sub.setTrialEndsAt(NOW.minusSeconds(10));
        sub.setAssignmentSource("MANUAL");
        Payment invoice = pendingPayment("2980.00");
        invoice.setProviderOrderId(null);
        invoice.setProviderLinkId("plink_1");
        invoice.setPendingPlanId("plan-2");
        invoice.setPendingSeats(5);
        invoice.setPendingBillingCycle("YEARLY");
        when(paymentRepository.findFirstByProviderOrderId("plink_1")).thenReturn(Optional.empty());
        when(paymentRepository.findFirstByProviderLinkId("plink_1")).thenReturn(Optional.of(invoice));
        when(paymentRepository.claimVerifiedPayment("pay-row-1", "pay-1", NOW)).thenReturn(1);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(planRepository.findById("plan-2")).thenReturn(Optional.of(plan("plan-2", 20_000, 200_000)));
        when(planConfigService.snapshotFromPlan(any(Plan.class))).thenReturn(
                new SubscriptionSnapshotValuesDTO(2, "FIXED_PER_SEAT", 20_000, 200_000,
                        0, 500, "TWELVE_MONTHS", "[]", "[\"attendance\"]"));

        assertThat(service.settleVerifiedRenewal("plink_1", "pay-1", 298_000)).isTrue();

        assertThat(sub.getPlanId()).isEqualTo("plan-2");
        assertThat(sub.getSeats()).isEqualTo(5);
        assertThat(sub.getBillingCycle()).isEqualTo("YEARLY");
        assertThat(sub.getStatus()).isEqualTo("ACTIVE");
        assertThat(sub.getTrialEndsAt()).isNull();
        assertThat(sub.getCurrentPeriodEnd())
                .isEqualTo(SubscriptionPeriodCalculator.addMonthsClamped(NOW, 12));
        assertThat(sub.getAssignmentSource()).isNull();
        verify(subscriptionRepository).save(sub);
        // The new plan's terms become the governing snapshot.
        verify(snapshotRepository).save(any(SubscriptionSnapshot.class));
    }

    @Test
    void paymentLinkReplayWithTheSamePaymentIdDoesNotApplyAgain() {
        Payment settled = pendingPayment("2980.00");
        settled.setStatus("PAID");
        settled.setProviderPaymentId("pay-1");
        settled.setProviderLinkId("plink_1");
        settled.setPendingPlanId("plan-2");
        when(paymentRepository.findFirstByProviderOrderId("plink_1")).thenReturn(Optional.empty());
        when(paymentRepository.findFirstByProviderLinkId("plink_1")).thenReturn(Optional.of(settled));

        assertThat(service.settleVerifiedRenewal("plink_1", "pay-1", 298_000)).isTrue();

        verify(paymentRepository, never()).claimVerifiedPayment(any(), any(), any());
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void confirmationReplayReturnsSuccessWithoutExtendingAgain() {
        Subscription sub = subscription("ACTIVE", "MONTHLY", 10, NOW.plusSeconds(86_400));
        Instant originalEnd = sub.getCurrentPeriodEnd();
        Payment settled = pendingPayment("1490.00");
        settled.setStatus("PAID");
        settled.setProviderPaymentId("pay-1");
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(paymentRepository.findFirstByProviderOrderId("order-1")).thenReturn(Optional.of(settled));
        when(razorpayService.verifyPaymentSignature("order-1", "pay-1", "sig")).thenReturn(true);
        when(razorpayService.fetchPayment("pay-1")).thenReturn(
                new RazorpayPaymentDTO("pay-1", "order-1", 149_000, "INR", "captured", true));
        when(paymentRepository.findFirstByProviderPaymentId("pay-1")).thenReturn(Optional.of(settled));

        service.confirmRenewal("sub-1", new ConfirmRenewalRequest("order-1", "pay-1", "sig"));

        assertThat(sub.getCurrentPeriodEnd()).isEqualTo(originalEnd);
        verify(paymentRepository, never()).claimVerifiedPayment(any(), any(), any());
        verify(subscriptionRepository, never()).save(any());
    }

    // ------------------------------------------------------ webhook settling

    @Test
    void webhookSettlementExtendsOnceAndReplayIsANoOp() {
        Subscription sub = subscription("TRIAL", "MONTHLY", 10, NOW.plusSeconds(86_400));
        Payment pending = pendingPayment("1490.00");
        when(paymentRepository.findFirstByProviderOrderId("order-1")).thenReturn(Optional.of(pending));
        when(paymentRepository.claimVerifiedPayment(eq("pay-row-1"), eq("pay-1"), any())).thenReturn(1);
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        Instant expectedEnd = SubscriptionPeriodCalculator.nextPeriodEnd(
                sub.getCurrentPeriodEnd(), "MONTHLY", NOW);

        assertThat(service.settleVerifiedRenewal("order-1", "pay-1", 149_000)).isTrue();
        assertThat(sub.getCurrentPeriodEnd()).isEqualTo(expectedEnd);
        assertThat(sub.getStatus()).isEqualTo("ACTIVE");

        // Gateway replay: the row is now PAID with the same payment id.
        pending.setStatus("PAID");
        pending.setProviderPaymentId("pay-1");
        assertThat(service.settleVerifiedRenewal("order-1", "pay-1", 149_000)).isTrue();
        assertThat(sub.getCurrentPeriodEnd()).isEqualTo(expectedEnd);
        verify(subscriptionRepository).save(sub);
    }

    @Test
    void webhookSettlementLosingTheRaceExtendsNothing() {
        Payment pending = pendingPayment("1490.00");
        when(paymentRepository.findFirstByProviderOrderId("order-1")).thenReturn(Optional.of(pending));
        when(paymentRepository.claimVerifiedPayment(eq("pay-row-1"), eq("pay-1"), any())).thenReturn(0);
        when(paymentRepository.findFirstByProviderPaymentId("pay-1")).thenReturn(Optional.empty());

        assertThat(service.settleVerifiedRenewal("order-1", "pay-1", 149_000)).isFalse();
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void unknownOrderAndMismatchedAmountAreNotSettled() {
        when(paymentRepository.findFirstByProviderOrderId("missing")).thenReturn(Optional.empty());
        assertThat(service.settleVerifiedRenewal("missing", "pay-1", 149_000)).isFalse();

        Payment pending = pendingPayment("1490.00");
        when(paymentRepository.findFirstByProviderOrderId("order-1")).thenReturn(Optional.of(pending));
        assertThat(service.settleVerifiedRenewal("order-1", "pay-1", 100)).isFalse();
        verify(paymentRepository).markPendingPaymentFailed(eq("pay-row-1"), any());
        verify(paymentRepository, never()).claimVerifiedPayment(any(), any(), any());
    }

    @Test
    void failedGatewayPaymentMarksOnlyPendingInvoice() {
        Payment pending = pendingPayment("1490.00");
        when(paymentRepository.findFirstByProviderOrderId("order-1")).thenReturn(Optional.of(pending));
        when(paymentRepository.markPendingPaymentFailed("pay-row-1", "card declined")).thenReturn(1);

        assertThat(service.markRenewalPaymentFailed("order-1", "card declined")).isTrue();

        pending.setStatus("PAID");
        assertThat(service.markRenewalPaymentFailed("order-1", "card declined")).isFalse();
    }

    @Test
    void settlementRefusesAZeroAmountForAPricedInvoice() {
        Payment pending = pendingPayment("1490.00");
        when(paymentRepository.findFirstByProviderOrderId("order-1")).thenReturn(Optional.of(pending));
        when(paymentRepository.claimVerifiedPayment(eq("pay-row-1"), eq("pay-1"), any())).thenReturn(1);
        Subscription sub = subscription("ACTIVE", "MONTHLY", 10, NOW.plusSeconds(86_400));
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));

        assertThat(service.settleVerifiedRenewal("order-1", "pay-1", 0)).isFalse();

        verify(paymentRepository, never()).claimVerifiedPayment(any(), any(), any());
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void operatorSeatChangeRecordsAManualAssignment() {
        Subscription sub = subscription("ACTIVE", "MONTHLY", 10, NOW.plusSeconds(86_400));
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any(Subscription.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.patchSubscription("sub-1", new SubscriptionPatchRequest(null, null, null, 20));

        assertThat(sub.getSeats()).isEqualTo(20);
        assertThat(sub.getAssignmentSource()).isEqualTo("MANUAL");
    }

    /** Subscription + gateway order lookup shared by the confirmation tests. */
    private Subscription stubConfirmLookup() {
        Subscription sub = subscription("TRIAL", "MONTHLY", 10, NOW.plusSeconds(86_400));
        when(subscriptionRepository.findById("sub-1")).thenReturn(Optional.of(sub));
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan("plan-1", 14_900, 149_000)));
        when(paymentRepository.findFirstByProviderOrderId("order-1"))
                .thenReturn(Optional.of(pendingPayment("1490.00")));
        return sub;
    }
}
