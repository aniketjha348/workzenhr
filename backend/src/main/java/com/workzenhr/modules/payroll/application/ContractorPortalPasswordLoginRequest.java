package com.workzenhr.modules.payroll.application;

/**
 * Public password-login payload (Wave W3/V35;
 * {@code POST /api/v1/public/contractors/session/password}): the
 * contractor's per-tenant {@code contractorCode} (unique per tenant
 * since V22) plus the raw portal password set by HR. The tenant is
 * NEVER taken from this body — it is resolved server-side from the
 * request host ({@code TenantContextHolder}, bound by
 * {@code TenantResolutionFilter}); an unresolved/inactive host tenant
 * answers the same generic 403 as a wrong code or password. On success
 * the response is the ordinary {@link ContractorSessionExchangeResponse}
 * (raw session token once, contractor name, 12h expiry) — no payslip
 * data, exactly like the portal-token exchange.
 */
public record ContractorPortalPasswordLoginRequest(
        String contractorCode,
        String password) {
}
