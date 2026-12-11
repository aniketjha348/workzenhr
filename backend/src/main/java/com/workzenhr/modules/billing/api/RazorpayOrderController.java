package com.workzenhr.modules.billing.api;

import com.workzenhr.modules.billing.application.RazorpayOrderRequest;
import com.workzenhr.modules.billing.application.RazorpayOrderService;
import com.workzenhr.modules.billing.application.RazorpaySignupOrderResponseDTO;
import com.workzenhr.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Paid-plan signup checkout order. TS source:
 * {@code src/app/api/v1/auth/razorpay-order} (stub to
 * {@code modules/auth/api/auth/razorpay-order/route.ts}, domain operation in
 * {@code modules/auth/services/razorpay-order.service.server.ts} using
 * billing's {@code razorpay.server}). Public (no workspace yet); the TS
 * route-side gates (marketing-host surface, IP rate limit, configured
 * check) belong to the auth foundation — not reproduced here (see MODULE.md).
 */
@RestController
@RequestMapping("/api/v1/auth/razorpay-order")
public class RazorpayOrderController {

    private final RazorpayOrderService razorpayOrderService;

    public RazorpayOrderController(RazorpayOrderService razorpayOrderService) {
        this.razorpayOrderService = razorpayOrderService;
    }

    @PostMapping
    public ApiResponse<RazorpaySignupOrderResponseDTO> createRazorpaySignupOrder(
            @Valid @RequestBody RazorpayOrderRequest request) {
        return ApiResponse.ok(razorpayOrderService.createRazorpaySignupOrder(request));
    }
}
