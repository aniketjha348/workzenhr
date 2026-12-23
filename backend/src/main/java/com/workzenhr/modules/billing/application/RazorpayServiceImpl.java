package com.workzenhr.modules.billing.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Razorpay gateway client — port of TS {@code services/razorpay.server.ts}
 * (no SDK; HMAC-SHA256 signature checks; credentials come from the
 * environment only: {@code RAZORPAY_KEY_ID}, {@code RAZORPAY_KEY_SECRET},
 * {@code RAZORPAY_WEBHOOK_SECRET}).
 *
 * <p>Fail-closed: with no key id/secret the client reports
 * {@link #razorpayConfigured()} = false, order creation, payment fetch and
 * public-key reads throw {@code PAYMENTS_NOT_CONFIGURED} (503), and webhook
 * verification returns false. No order is ever fabricated and no signature
 * is ever accepted without the matching secret. When configured, requests go
 * through {@link RazorpayTransport} (Basic auth, 5s/15s timeouts); gateway
 * rejections surface as 502 {@code PAYMENT_GATEWAY_ERROR}, never as a fake
 * PAID state.</p>
 */
@Service
public class RazorpayServiceImpl implements RazorpayService {

    private static final Logger log = LoggerFactory.getLogger(RazorpayServiceImpl.class);

    public static final String DEFAULT_BASE_URL = "https://api.razorpay.com/v1";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final RazorpayTransport transport;
    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final String baseUrl;

    /** Legacy/test construction: unconfigured gateway (fail-closed). */
    public RazorpayServiceImpl() {
        this(null, "", "", "", DEFAULT_BASE_URL);
    }

    @Autowired
    public RazorpayServiceImpl(
            RazorpayTransport transport,
            @Value("${workzenhr.billing.razorpay.key-id:}") String keyId,
            @Value("${workzenhr.billing.razorpay.key-secret:}") String keySecret,
            @Value("${workzenhr.billing.razorpay.webhook-secret:}") String webhookSecret,
            @Value("${workzenhr.billing.razorpay.base-url:" + DEFAULT_BASE_URL + "}") String baseUrl) {
        this.transport = transport;
        this.keyId = keyId == null ? "" : keyId.trim();
        this.keySecret = keySecret == null ? "" : keySecret.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        String base = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim();
        this.baseUrl = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    static BusinessException notConfigured() {
        return new BusinessException(
                "PAYMENTS_NOT_CONFIGURED", 503, "Payments are not configured for this workspace.");
    }

    private static BusinessException gatewayError() {
        return new BusinessException("PAYMENT_GATEWAY_ERROR", 502,
                "The payment gateway did not accept the request. Please retry.");
    }

    private boolean configured() {
        return transport != null && !keyId.isBlank() && !keySecret.isBlank();
    }

    private void requireConfigured() {
        if (!configured()) {
            throw notConfigured();
        }
    }

    @Override
    public boolean razorpayConfigured() {
        return configured();
    }

    @Override
    public String publicKeyId() {
        requireConfigured();
        return keyId;
    }

    @Override
    public RazorpayOrderDTO createOrder(CreateRazorpayOrderRequestDTO request) {
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, "Order request is required.");
        }
        if (request.amountPaise() < 100) {
            throw new BusinessException("INVALID_AMOUNT", 422,
                    "The payment amount must be at least ₹1.");
        }
        requireConfigured();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("amount", request.amountPaise());
        payload.put("currency", "INR");
        payload.put("receipt", request.receipt() == null ? "" : request.receipt());
        payload.put("notes", request.notes() == null ? Map.of() : request.notes());
        JsonNode response = call("POST", "/orders", writeJson(payload));
        RazorpayOrderDTO order = new RazorpayOrderDTO(
                text(response, "id"),
                longValue(response, "amount"),
                text(response, "currency"),
                text(response, "status"),
                text(response, "receipt"));
        if (order.id() == null || order.id().isBlank()) {
            throw gatewayError();
        }
        return order;
    }

    @Override
    public RazorpayPaymentLinkDTO createPaymentLink(CreatePaymentLinkRequestDTO request) {
        if (request == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "Payment link request is required.");
        }
        if (request.amountPaise() < 100) {
            throw new BusinessException("INVALID_AMOUNT", 422,
                    "The payment amount must be at least ₹1.");
        }
        requireConfigured();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("amount", request.amountPaise());
        payload.put("currency", isBlank(request.currency()) ? "INR" : request.currency().trim());
        if (!isBlank(request.referenceId())) {
            payload.put("reference_id", request.referenceId().trim());
        }
        if (!isBlank(request.description())) {
            payload.put("description", request.description().trim());
        }
        if (!isBlank(request.callbackUrl())) {
            payload.put("callback_url", request.callbackUrl().trim());
            payload.put("callback_method", "get");
        }
        if (request.notes() != null && !request.notes().isEmpty()) {
            payload.put("notes", request.notes());
        }
        if (request.expireByEpochSeconds() != null && request.expireByEpochSeconds() > 0) {
            payload.put("expire_by", request.expireByEpochSeconds());
        }
        JsonNode response = call("POST", "/payment_links/", writeJson(payload));
        RazorpayPaymentLinkDTO link = new RazorpayPaymentLinkDTO(
                text(response, "id"),
                text(response, "short_url"),
                text(response, "status"),
                longValue(response, "amount"),
                text(response, "reference_id"));
        if (isBlank(link.id()) || isBlank(link.shortUrl())) {
            // A link without its hosted URL cannot be handed to the browser.
            throw gatewayError();
        }
        return link;
    }

    @Override
    public RazorpayPaymentDTO fetchPayment(String paymentId) {
        if (paymentId == null || paymentId.isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, "Payment id is required.");
        }
        requireConfigured();
        String encoded = URLEncoder.encode(paymentId.trim(), StandardCharsets.UTF_8);
        JsonNode response = call("GET", "/payments/" + encoded, null);
        RazorpayPaymentDTO payment = new RazorpayPaymentDTO(
                text(response, "id"),
                text(response, "order_id"),
                longValue(response, "amount"),
                text(response, "currency"),
                text(response, "status"),
                response.path("captured").asBoolean(false));
        if (payment.id() == null || payment.id().isBlank()) {
            throw gatewayError();
        }
        return payment;
    }

    @Override
    public boolean verifyPaymentSignature(String orderId, String paymentId, String signature) {
        requireConfigured();
        if (isBlank(orderId) || isBlank(paymentId) || isBlank(signature)) {
            return false;
        }
        String expected = hmacSha256Hex(keySecret, orderId + "|" + paymentId);
        return constantTimeEquals(expected, signature.trim());
    }

    @Override
    public boolean verifyPaymentLinkSignature(String linkId, String referenceId, String linkStatus,
                                              String paymentId, String signature) {
        requireConfigured();
        if (isBlank(linkId) || isBlank(referenceId) || isBlank(linkStatus)
                || isBlank(paymentId) || isBlank(signature)) {
            return false;
        }
        String expected = hmacSha256Hex(keySecret,
                linkId + "|" + referenceId + "|" + linkStatus + "|" + paymentId);
        return constantTimeEquals(expected, signature.trim());
    }

    @Override
    public boolean verifyWebhookSignature(String rawBody, String signature) {
        if (webhookSecret.isBlank() || isBlank(signature) || rawBody == null) {
            return false;
        }
        String expected = hmacSha256Hex(webhookSecret, rawBody);
        return constantTimeEquals(expected, signature.trim());
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private JsonNode call(String method, String path, String jsonBody) {
        String authorization = "Basic " + Base64.getEncoder().encodeToString(
                (keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
        RazorpayTransport.Response response;
        try {
            response = transport.send(method, baseUrl + path, authorization, jsonBody);
        } catch (RuntimeException ex) {
            log.error("Razorpay {} {} failed: {}", method, path, ex.getMessage());
            throw gatewayError();
        }
        if (response == null || response.status() < 200 || response.status() >= 300) {
            int status = response == null ? 0 : response.status();
            String detail = response == null || response.body() == null ? "" : response.body();
            log.error("Razorpay {} {} rejected (status {}, body {})",
                    method, path, status, detail.substring(0, Math.min(detail.length(), 500)));
            throw gatewayError();
        }
        try {
            return JSON.readTree(response.body() == null || response.body().isBlank()
                    ? "{}" : response.body());
        } catch (Exception ex) {
            log.error("Razorpay {} {} returned an unparseable body", method, path);
            throw gatewayError();
        }
    }

    private static String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "The payment request could not be encoded.");
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asText();
        return text == null || text.isEmpty() ? null : text;
    }

    private static long longValue(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? 0L : value.asLong(0L);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    static String hmacSha256Hex(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HmacSHA256 is unavailable", ex);
        }
    }

    private static boolean constantTimeEquals(String expected, String received) {
        if (expected == null || received == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                received.getBytes(StandardCharsets.UTF_8));
    }
}
