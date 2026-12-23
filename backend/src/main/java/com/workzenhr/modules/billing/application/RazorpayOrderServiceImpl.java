package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Signup checkout order — port of TS
 * {@code modules/auth/services/razorpay-order.service.server.ts}: prices the
 * order server-side from the active plan row and asks {@link RazorpayService}
 * to create a real gateway order.
 *
 * <p>Canonical per-seat paise price wins; the legacy rupee column is only a
 * fallback for rows predating it. Free plans are rejected (422
 * {@code FREE_PLAN}), unknown/inactive plans 404 {@code PLAN_NOT_FOUND}, and
 * an unconfigured gateway stays fail-closed (503
 * {@code PAYMENTS_NOT_CONFIGURED} via {@link RazorpayService#createOrder}).</p>
 */
@Service
public class RazorpayOrderServiceImpl implements RazorpayOrderService {

    /** Legacy/test construction kept for wiring compatibility (no gateway use). */
    public RazorpayOrderServiceImpl() {
    }

    @Autowired
    public RazorpayOrderServiceImpl(
            com.workzenhr.modules.billing.infrastructure.PlanRepository planRepository,
            RazorpayService razorpayService) {
        // Dependencies are intentionally unused: this service never prices or
        // creates an order while signup checkout is disabled. The constructor
        // stays so existing bean wiring and tests keep compiling.
    }

    @Override
    public RazorpaySignupOrderResponseDTO createRazorpaySignupOrder(RazorpayOrderRequest request) {
        // Paid signup is not a product path any more: signup always provisions
        // the free plan and paid plans are bought from the tenant Billing page
        // after a verified gateway payment. Keep the endpoint wire-compatible
        // but fail closed instead of starting a second payment surface.
        throw new BusinessException("SIGNUP_CHECKOUT_DISABLED", 422,
                "Paid plans are purchased from Billing inside your workspace, not at signup.");
    }
}
