package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;
import org.springframework.stereotype.Service;

/**
 * Razorpay gateway client — fail-closed stub (no gateway configured).
 *
 * <p>Per wave instruction every method throws
 * {@code PAYMENTS_NOT_CONFIGURED} (503, the TS
 * {@code credentials()} rejection in {@code services/razorpay.server.ts}):
 * no keys are read, no orders are fabricated, no signature is ever
 * "verified" against missing secrets. A real implementation must read
 * {@code RAZORPAY_KEY_ID}/{@code RAZORPAY_KEY_SECRET}/
 * {@code RAZORPAY_WEBHOOK_SECRET} from the environment and call the
 * Razorpay API from the infrastructure layer; until then this surface
 * stays closed.
 */
@Service
public class RazorpayServiceImpl implements RazorpayService {

    static BusinessException notConfigured() {
        return new BusinessException(
                "PAYMENTS_NOT_CONFIGURED", 503, "Payments are not configured for this workspace.");
    }

    @Override
    public boolean razorpayConfigured() {
        throw notConfigured();
    }

    @Override
    public String publicKeyId() {
        throw notConfigured();
    }

    @Override
    public RazorpayOrderDTO createOrder(CreateRazorpayOrderRequestDTO request) {
        throw notConfigured();
    }

    @Override
    public RazorpayPaymentDTO fetchPayment(String paymentId) {
        throw notConfigured();
    }

    @Override
    public boolean verifyPaymentSignature(String orderId, String paymentId, String signature) {
        throw notConfigured();
    }

    @Override
    public boolean verifyWebhookSignature(String rawBody, String signature) {
        throw notConfigured();
    }
}
