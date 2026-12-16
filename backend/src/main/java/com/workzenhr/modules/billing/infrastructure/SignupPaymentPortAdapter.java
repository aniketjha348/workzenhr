package com.workzenhr.modules.billing.infrastructure;

import com.workzenhr.modules.billing.application.RazorpayOrderRequest;
import com.workzenhr.modules.billing.application.RazorpayOrderService;
import com.workzenhr.modules.billing.application.RazorpaySignupOrderResponseDTO;
import com.workzenhr.platform.tenant.SignupPaymentPort;
import org.springframework.stereotype.Component;

/**
 * Billing-side implementation of the auth-owned signup checkout port:
 * delegates to {@link RazorpayOrderService} (server-side plan pricing +
 * fail-closed gateway order creation) so the auth module never imports the
 * billing module.
 */
@Component
public class SignupPaymentPortAdapter implements SignupPaymentPort {

    private final RazorpayOrderService razorpayOrderService;

    public SignupPaymentPortAdapter(RazorpayOrderService razorpayOrderService) {
        this.razorpayOrderService = razorpayOrderService;
    }

    @Override
    public SignupOrder createSignupOrder(String planKey, int seats) {
        RazorpaySignupOrderResponseDTO order = razorpayOrderService
                .createRazorpaySignupOrder(new RazorpayOrderRequest(planKey, seats));
        return new SignupOrder(
                order.orderId(),
                order.amount(),
                order.currency(),
                order.keyId(),
                order.plan() == null ? null : order.plan().key(),
                order.plan() == null ? null : order.plan().name(),
                order.seats());
    }
}
