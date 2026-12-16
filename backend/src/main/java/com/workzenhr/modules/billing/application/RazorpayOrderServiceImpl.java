package com.workzenhr.modules.billing.application;

import org.springframework.stereotype.Service;

/**
 * Signup checkout order — fail-closed stub (no gateway configured).
 *
 * <p>TS {@code modules/auth/services/razorpay-order.service.server.ts}
 * computes the amount server-side from the active plan row and creates a
 * real Razorpay order via {@code RazorpayService}. With no gateway wired
 * (see {@link RazorpayServiceImpl}) this throws
 * {@code PAYMENTS_NOT_CONFIGURED} (503) before touching any plan or
 * fabricating an order id — a fake order would let a signup proceed as
 * if payment were possible.
 */
@Service
public class RazorpayOrderServiceImpl implements RazorpayOrderService {

    @Override
    public RazorpaySignupOrderResponseDTO createRazorpaySignupOrder(RazorpayOrderRequest request) {
        throw RazorpayServiceImpl.notConfigured();
    }
}
