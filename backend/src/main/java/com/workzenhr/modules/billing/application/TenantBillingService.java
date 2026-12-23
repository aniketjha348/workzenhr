package com.workzenhr.modules.billing.application;

import java.util.List;

/**
 * Tenant self-serve billing surface ({@code /api/v1/tenant/billing/**}).
 *
 * <p>Every method takes the server-derived tenant id (from the authenticated
 * session, never a request field) and operates on that tenant's single
 * subscription. Authorization ({@code billing:manage}) is enforced by the
 * controller; this service assumes it already holds.
 *
 * <p>Money rules: prices, seats and amounts are always computed server-side;
 * a plan upgrade is applied only after the gateway confirms the payment for
 * the exact invoice amount; a downgrade is scheduled at period end and never
 * deletes data.
 */
public interface TenantBillingService {

    TenantBillingSummaryDTO summary(String tenantId);

    List<TenantBillingPlanDTO> plans(String tenantId);

    TenantBillingQuoteDTO quote(String tenantId, TenantBillingQuoteRequest request);

    TenantBillingChangeResultDTO change(String tenantId, TenantBillingChangeRequest request,
                                        String actorEmail, String actorRole);

    TenantBillingSummaryDTO cancel(String tenantId, String actorEmail, String actorRole);

    TenantBillingSummaryDTO resume(String tenantId, String actorEmail, String actorRole);

    PaymentListResponseDTO invoices(String tenantId, int page, int pageSize);

    TenantBillingSummaryDTO confirm(String tenantId, TenantBillingConfirmRequest request);
}
