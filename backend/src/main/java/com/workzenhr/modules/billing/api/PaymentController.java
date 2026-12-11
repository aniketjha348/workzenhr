package com.workzenhr.modules.billing.api;

import com.workzenhr.modules.billing.application.PaymentDTO;
import com.workzenhr.modules.billing.application.PaymentDetailDTO;
import com.workzenhr.modules.billing.application.PaymentListQueryDTO;
import com.workzenhr.modules.billing.application.PaymentListResponseDTO;
import com.workzenhr.modules.billing.application.PaymentService;
import com.workzenhr.modules.billing.application.SinglePaymentResponseDTO;
import com.workzenhr.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Platform payments/invoices. TS source: {@code src/app/api/v1/platform/payments}
 * (stubs to {@code modules/billing/api/payments}); role gates in TS are
 * SUPPORT (list, detail) / OPERATIONS (retry) via the auth foundation —
 * not reproduced here (see MODULE.md).
 */
@RestController
@RequestMapping("/api/v1/platform/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping
    public ApiResponse<PaymentListResponseDTO> listPayments(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String tenantId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int pageSize) {
        int cappedPageSize = Math.min(pageSize, 100);
        PaymentListQueryDTO query = new PaymentListQueryDTO(status, search, tenantId, page, cappedPageSize);
        return ApiResponse.ok(paymentService.listPayments(query));
    }

    @GetMapping("/{id}")
    public ApiResponse<PaymentDetailDTO> getPayment(@PathVariable String id) {
        return ApiResponse.ok(paymentService.getPayment(id));
    }

    @PostMapping("/{id}/retry")
    public ApiResponse<SinglePaymentResponseDTO> retryPayment(@PathVariable String id) {
        PaymentDTO payment = paymentService.retryPayment(id);
        return ApiResponse.ok(new SinglePaymentResponseDTO(payment));
    }
}
