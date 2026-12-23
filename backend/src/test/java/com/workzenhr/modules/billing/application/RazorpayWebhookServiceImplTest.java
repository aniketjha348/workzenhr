package com.workzenhr.modules.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * BILL-01 webhook: signature is checked before parsing, settlement is
 * idempotent, and unknown/duplicate events are acknowledged (never retried).
 */
class RazorpayWebhookServiceImplTest {

    private static final String CAPTURED = """
            {"event":"payment.captured","payload":{"payment":{"entity":
            {"id":"pay_1","order_id":"order_1","amount":149000}}}}""";
    private static final String FAILED = """
            {"event":"payment.failed","payload":{"payment":{"entity":
            {"order_id":"order_1","error_description":"card declined"}}}}""";
    private static final String LINK_PAID = """
            {"event":"payment_link.paid","payload":{"payment_link":{"entity":
            {"id":"plink_1","reference_id":"upgrade_1","status":"paid",
             "payments":[{"payment_id":"pay_1","amount":149000}]}}}}""";

    private RazorpayService razorpayService;
    private SubscriptionService subscriptionService;
    private RazorpayWebhookServiceImpl service;

    @BeforeEach
    void setUp() {
        razorpayService = mock(RazorpayService.class);
        subscriptionService = mock(SubscriptionService.class);
        service = new RazorpayWebhookServiceImpl(razorpayService, subscriptionService);
    }

    @Test
    void invalidSignatureIs401AndNothingIsProcessed() {
        when(razorpayService.verifyWebhookSignature(CAPTURED, "bad")).thenReturn(false);

        assertThatThrownBy(() -> service.handle(CAPTURED, "bad"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCodes.UNAUTHORIZED);
                    assertThat(((BusinessException) e).status()).isEqualTo(401);
                });
        verify(subscriptionService, never()).settleVerifiedRenewal(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void capturedPaymentSettlesTheMatchingOrder() {
        when(razorpayService.verifyWebhookSignature(CAPTURED, "sig")).thenReturn(true);
        when(subscriptionService.settleVerifiedRenewal("order_1", "pay_1", 149_000)).thenReturn(true);

        RazorpayWebhookResult result = service.handle(CAPTURED, "sig");

        assertThat(result.eventType()).isEqualTo("payment.captured");
        assertThat(result.outcome()).isEqualTo("SETTLED");
    }

    @Test
    void replayedCapturedPaymentIsAcknowledgedAsIgnored() {
        when(razorpayService.verifyWebhookSignature(CAPTURED, "sig")).thenReturn(true);
        // Already settled by the checkout confirmation or an earlier replay.
        when(subscriptionService.settleVerifiedRenewal("order_1", "pay_1", 149_000)).thenReturn(false);

        RazorpayWebhookResult result = service.handle(CAPTURED, "sig");

        assertThat(result.outcome()).isEqualTo("IGNORED");
    }

    @Test
    void failedPaymentIsRecordedForRecovery() {
        when(razorpayService.verifyWebhookSignature(FAILED, "sig")).thenReturn(true);
        when(subscriptionService.markRenewalPaymentFailed("order_1", "card declined")).thenReturn(true);

        RazorpayWebhookResult result = service.handle(FAILED, "sig");

        assertThat(result.eventType()).isEqualTo("payment.failed");
        assertThat(result.outcome()).isEqualTo("RECORDED");
    }

    @Test
    void paidPaymentLinkSettlesTheMatchingInvoice() {
        when(razorpayService.verifyWebhookSignature(LINK_PAID, "sig")).thenReturn(true);
        when(subscriptionService.settleVerifiedRenewal("plink_1", "pay_1", 149_000)).thenReturn(true);

        RazorpayWebhookResult result = service.handle(LINK_PAID, "sig");

        assertThat(result.eventType()).isEqualTo("payment_link.paid");
        assertThat(result.outcome()).isEqualTo("SETTLED");
    }

    @Test
    void unknownEventIsIgnored() {
        String body = "{\"event\":\"refund.processed\",\"payload\":{}}";
        when(razorpayService.verifyWebhookSignature(body, "sig")).thenReturn(true);

        assertThat(service.handle(body, "sig").outcome()).isEqualTo("IGNORED");
    }

    @Test
    void orderPaidWithoutAPaymentEntityIsIgnored() {
        String body = "{\"event\":\"order.paid\",\"payload\":{\"order\":{\"entity\":{\"id\":\"order_1\"}}}}";
        when(razorpayService.verifyWebhookSignature(body, "sig")).thenReturn(true);

        assertThat(service.handle(body, "sig").outcome()).isEqualTo("IGNORED");
    }

    @Test
    void malformedBodyAfterAValidSignatureIsIgnoredNotRetried() {
        when(razorpayService.verifyWebhookSignature("not-json", "sig")).thenReturn(true);

        RazorpayWebhookResult result = service.handle("not-json", "sig");

        assertThat(result.eventType()).isNull();
        assertThat(result.outcome()).isEqualTo("IGNORED");
    }
}
