package com.workzenhr.modules.billing.application;

/**
 * Payment/invoice operations — port of
 * {@code services/payment.service.server.ts} ({@code listPayments},
 * {@code getPayment}, {@code retryPayment}).
 *
 * <p>Retry keeps the TS rules: only FAILED payments, deleted-tenant guard,
 * atomic state-claim (see {@code PaymentRepository#claimPaymentRetry}), and
 * the production {@code PAYMENTS_NOT_CONFIGURED} fail-closed gate for the
 * console gateway driver. Tenant name/slug/branding stitching needs the
 * tenant contract (TODO in MODULE.md).
 */
public interface PaymentService {

    PaymentListResponseDTO listPayments(PaymentListQueryDTO query);

    PaymentDetailDTO getPayment(String id);

    PaymentDTO retryPayment(String id);
}
