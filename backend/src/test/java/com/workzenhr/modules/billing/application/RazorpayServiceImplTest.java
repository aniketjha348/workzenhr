package com.workzenhr.modules.billing.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.workzenhr.common.BusinessException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Razorpay client: fail-closed config, gateway calls, HMAC verification. */
class RazorpayServiceImplTest {

    private static final String KEY_ID = "rzp_test_key";
    private static final String KEY_SECRET = "rzp_test_secret";
    private static final String WEBHOOK_SECRET = "whsec_test";

    private static final class FakeTransport implements RazorpayTransport {
        final List<String> calls = new ArrayList<>();
        String lastMethod;
        String lastUrl;
        String lastAuthorization;
        String lastBody;
        Response response = new Response(200, "{}");
        RuntimeException failure;

        @Override
        public Response send(String method, String url, String authorization, String jsonBody) {
            lastMethod = method;
            lastUrl = url;
            lastAuthorization = authorization;
            lastBody = jsonBody;
            calls.add(method + " " + url);
            if (failure != null) {
                throw failure;
            }
            return response;
        }
    }

    private static RazorpayServiceImpl configured(FakeTransport transport) {
        return new RazorpayServiceImpl(transport, KEY_ID, KEY_SECRET, WEBHOOK_SECRET,
                "https://api.razorpay.com/v1");
    }

    @Test
    void configuredClientReportsPublicKeyAndCreatesOrder() {
        FakeTransport transport = new FakeTransport();
        transport.response = new RazorpayTransport.Response(200,
                "{\"id\":\"order_ABC123\",\"amount\":249000,\"currency\":\"INR\",\"status\":\"created\","
                        + "\"receipt\":\"signup_1\"}");
        RazorpayServiceImpl service = configured(transport);

        assertTrue(service.razorpayConfigured());
        assertEquals(KEY_ID, service.publicKeyId());

        RazorpayOrderDTO order = service.createOrder(new CreateRazorpayOrderRequestDTO(
                249000L, "signup_1", Map.of("planKey", "professional", "seats", "10")));

        assertEquals("POST", transport.lastMethod);
        assertEquals("https://api.razorpay.com/v1/orders", transport.lastUrl);
        // Basic auth built from key id + secret (base64 "rzp_test_key:rzp_test_secret").
        assertEquals("Basic cnpwX3Rlc3Rfa2V5OnJ6cF90ZXN0X3NlY3JldA==", transport.lastAuthorization);
        assertTrue(transport.lastBody.contains("\"amount\":249000"));
        assertTrue(transport.lastBody.contains("\"currency\":\"INR\""));
        assertTrue(transport.lastBody.contains("\"receipt\":\"signup_1\""));
        assertTrue(transport.lastBody.contains("\"planKey\":\"professional\""));
        assertEquals("order_ABC123", order.id());
        assertEquals(249000L, order.amount());
        assertEquals("INR", order.currency());
        assertEquals("created", order.status());
        assertEquals("signup_1", order.receipt());
    }

    @Test
    void minimumAmountAndNullRequestAreRejectedBeforeCallingGateway() {
        FakeTransport transport = new FakeTransport();
        RazorpayServiceImpl service = configured(transport);

        BusinessException tooSmall = assertThrows(BusinessException.class,
                () -> service.createOrder(new CreateRazorpayOrderRequestDTO(99L, "r", Map.of())));
        assertEquals("INVALID_AMOUNT", tooSmall.errorCode());
        assertEquals(422, tooSmall.status());

        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.createOrder(null));
        assertEquals("VALIDATION_FAILED", missing.errorCode());
        assertTrue(transport.calls.isEmpty());
    }

    @Test
    void gatewayRejectionNetworkFailureAndUnparseableBodyBecome502() {
        FakeTransport transport = new FakeTransport();
        transport.response = new RazorpayTransport.Response(400, "{\"error\":{\"description\":\"bad\"}}");
        RazorpayServiceImpl service = configured(transport);
        BusinessException rejected = assertThrows(BusinessException.class,
                () -> service.createOrder(new CreateRazorpayOrderRequestDTO(1000L, "r", Map.of())));
        assertEquals("PAYMENT_GATEWAY_ERROR", rejected.errorCode());
        assertEquals(502, rejected.status());

        transport.failure = new IllegalStateException("connect timed out");
        BusinessException network = assertThrows(BusinessException.class,
                () -> service.createOrder(new CreateRazorpayOrderRequestDTO(1000L, "r", Map.of())));
        assertEquals("PAYMENT_GATEWAY_ERROR", network.errorCode());

        transport.failure = null;
        transport.response = new RazorpayTransport.Response(200, "not-json");
        BusinessException parse = assertThrows(BusinessException.class,
                () -> service.createOrder(new CreateRazorpayOrderRequestDTO(1000L, "r", Map.of())));
        assertEquals("PAYMENT_GATEWAY_ERROR", parse.errorCode());

        transport.response = new RazorpayTransport.Response(200, "{\"amount\":1000}");
        BusinessException noId = assertThrows(BusinessException.class,
                () -> service.createOrder(new CreateRazorpayOrderRequestDTO(1000L, "r", Map.of())));
        assertEquals("PAYMENT_GATEWAY_ERROR", noId.errorCode());
    }

    @Test
    void fetchPaymentReadsGatewayRecordAndRejectsBlankId() {
        FakeTransport transport = new FakeTransport();
        transport.response = new RazorpayTransport.Response(200,
                "{\"id\":\"pay_XYZ\",\"order_id\":\"order_ABC123\",\"amount\":249000,"
                        + "\"currency\":\"INR\",\"status\":\"captured\",\"captured\":true}");
        RazorpayServiceImpl service = configured(transport);

        BusinessException blank = assertThrows(BusinessException.class,
                () -> service.fetchPayment(" "));
        assertEquals("VALIDATION_FAILED", blank.errorCode());

        RazorpayPaymentDTO payment = service.fetchPayment("pay_XYZ");
        assertEquals("GET", transport.lastMethod);
        assertEquals("https://api.razorpay.com/v1/payments/pay_XYZ", transport.lastUrl);
        assertEquals("pay_XYZ", payment.id());
        assertEquals("order_ABC123", payment.orderId());
        assertEquals(249000L, payment.amount());
        assertEquals("captured", payment.status());
        assertTrue(payment.captured());
    }

    @Test
    void paymentSignatureIsHmacOfOrderIdPipePaymentIdWithKeySecret() {
        FakeTransport transport = new FakeTransport();
        RazorpayServiceImpl service = configured(transport);
        String valid = RazorpayServiceImpl.hmacSha256Hex(KEY_SECRET, "order_ABC123|pay_XYZ");

        assertTrue(service.verifyPaymentSignature("order_ABC123", "pay_XYZ", valid));
        assertFalse(service.verifyPaymentSignature("order_ABC123", "pay_XYZ", "deadbeef"));
        assertFalse(service.verifyPaymentSignature("order_ABC123", "pay_XYZ", null));
        assertFalse(service.verifyPaymentSignature(null, "pay_XYZ", valid));
    }

    @Test
    void createsHostedPaymentLinkAndVerifiesItsSignature() {
        FakeTransport transport = new FakeTransport();
        transport.response = new RazorpayTransport.Response(200,
                "{\"id\":\"plink_1\",\"short_url\":\"https://rzp.io/i/abc\",\"status\":\"created\","
                        + "\"amount\":149000,\"reference_id\":\"upgrade_1\"}");
        RazorpayServiceImpl service = configured(transport);

        RazorpayPaymentLinkDTO link = service.createPaymentLink(new CreatePaymentLinkRequestDTO(
                149_000L, "INR", "upgrade_1", "Plan upgrade",
                "https://acme.workzenhr.in/app/billing",
                Map.of("tenantId", "tenant-1"), 1_893_456_000L));

        assertEquals("POST", transport.lastMethod);
        assertEquals("https://api.razorpay.com/v1/payment_links/", transport.lastUrl);
        assertTrue(transport.lastBody.contains("\"amount\":149000"));
        assertTrue(transport.lastBody.contains("\"reference_id\":\"upgrade_1\""));
        assertTrue(transport.lastBody.contains("\"callback_method\":\"get\""));
        assertTrue(transport.lastBody.contains(
                "\"callback_url\":\"https://acme.workzenhr.in/app/billing\""));
        assertTrue(transport.lastBody.contains("\"expire_by\":1893456000"));
        assertEquals("plink_1", link.id());
        assertEquals("https://rzp.io/i/abc", link.shortUrl());
        assertEquals("created", link.status());
        assertEquals(149_000L, link.amountPaise());
        assertEquals("upgrade_1", link.referenceId());

        String valid = RazorpayServiceImpl.hmacSha256Hex(
                KEY_SECRET, "plink_1|upgrade_1|paid|pay_1");
        assertTrue(service.verifyPaymentLinkSignature("plink_1", "upgrade_1", "paid", "pay_1", valid));
        assertFalse(service.verifyPaymentLinkSignature("plink_1", "upgrade_1", "paid", "pay_1", "deadbeef"));
        assertFalse(service.verifyPaymentLinkSignature("plink_1", "upgrade_1", "paid", "pay_1", null));
        assertFalse(service.verifyPaymentLinkSignature("plink_1", "upgrade_1", "paid", null, valid));
    }

    @Test
    void paymentLinkMinimumAmountIsRejectedBeforeCallingGateway() {
        FakeTransport transport = new FakeTransport();
        RazorpayServiceImpl service = configured(transport);

        BusinessException tooSmall = assertThrows(BusinessException.class,
                () -> service.createPaymentLink(new CreatePaymentLinkRequestDTO(
                        99L, "INR", "r", null, null, Map.of(), null)));
        assertEquals("INVALID_AMOUNT", tooSmall.errorCode());
        assertEquals(422, tooSmall.status());
        assertTrue(transport.calls.isEmpty());
    }

    @Test
    void webhookSignatureUsesWebhookSecretAndFailsClosedWithoutIt() {
        FakeTransport transport = new FakeTransport();
        RazorpayServiceImpl service = configured(transport);
        String rawBody = "{\"event\":\"payment.captured\"}";
        String valid = RazorpayServiceImpl.hmacSha256Hex(WEBHOOK_SECRET, rawBody);

        assertTrue(service.verifyWebhookSignature(rawBody, valid));
        assertFalse(service.verifyWebhookSignature(rawBody, "wrong"));
        assertFalse(service.verifyWebhookSignature(rawBody, null));
        assertFalse(service.verifyWebhookSignature(null, valid));

        RazorpayServiceImpl noWebhook = new RazorpayServiceImpl(transport, KEY_ID, KEY_SECRET, "",
                "https://api.razorpay.com/v1");
        assertFalse(noWebhook.verifyWebhookSignature(rawBody,
                RazorpayServiceImpl.hmacSha256Hex(WEBHOOK_SECRET, rawBody)));
        // Checkout verification still works: it only needs the key secret.
        assertTrue(noWebhook.verifyPaymentSignature("o", "p",
                RazorpayServiceImpl.hmacSha256Hex(KEY_SECRET, "o|p")));
    }
}
