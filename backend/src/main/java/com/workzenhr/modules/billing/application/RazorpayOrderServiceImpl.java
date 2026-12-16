package com.workzenhr.modules.billing.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.billing.domain.Plan;
import com.workzenhr.modules.billing.infrastructure.PlanRepository;
import java.util.Map;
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

    private final PlanRepository planRepository;
    private final RazorpayService razorpayService;

    /** Legacy/test construction: unconfigured gateway (fail-closed). */
    public RazorpayOrderServiceImpl() {
        this(null, null);
    }

    @Autowired
    public RazorpayOrderServiceImpl(PlanRepository planRepository, RazorpayService razorpayService) {
        this.planRepository = planRepository;
        this.razorpayService = razorpayService;
    }

    @Override
    public RazorpaySignupOrderResponseDTO createRazorpaySignupOrder(RazorpayOrderRequest request) {
        if (planRepository == null || razorpayService == null) {
            throw RazorpayServiceImpl.notConfigured();
        }
        if (request == null || request.planKey() == null || request.planKey().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422, "A plan key is required.");
        }
        if (request.seats() <= 0) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 422,
                    "At least one seat is required.");
        }
        String planKey = request.planKey().trim().toLowerCase(java.util.Locale.ROOT);
        Plan plan = planRepository.findByKey(planKey)
                .filter(Plan::isActive)
                .orElseThrow(() -> new BusinessException(
                        "PLAN_NOT_FOUND", 404, "The selected plan is not available."));
        long perSeatPaise = plan.getPerSeatMonthlyPaise() > 0
                ? plan.getPerSeatMonthlyPaise()
                : (long) plan.getPriceMonthly() * 100;
        if (perSeatPaise <= 0) {
            throw new BusinessException("FREE_PLAN", 422,
                    "The free plan does not need a payment.");
        }
        long amountPaise = perSeatPaise * request.seats();
        RazorpayOrderDTO order = razorpayService.createOrder(new CreateRazorpayOrderRequestDTO(
                amountPaise,
                "signup_" + System.currentTimeMillis(),
                Map.of("planKey", plan.getKey(), "seats", String.valueOf(request.seats()))));
        String keyId = razorpayService.publicKeyId();
        return new RazorpaySignupOrderResponseDTO(
                order.id(),
                order.amount(),
                order.currency(),
                keyId,
                new RazorpayOrderPlanDTO(plan.getKey(), plan.getName()),
                request.seats());
    }
}
