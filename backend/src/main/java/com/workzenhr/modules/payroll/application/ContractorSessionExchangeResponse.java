package com.workzenhr.modules.payroll.application;

import java.time.OffsetDateTime;

/**
 * Result of exchanging a contractor portal token for a portal session
 * (Wave U3). {@code sessionToken} is the RAW session token, returned
 * exactly once — only its SHA-256 hash is stored
 * ({@code payroll_contractor_session.token_hash}, V32) — and is
 * presented afterwards in the {@code X-Contractor-Session} header.
 * {@code expiresAt} is creation + 12h
 * ({@code ContractorPortalTokens.SESSION_TTL_HOURS}) and never slides.
 * Deliberately carries no payslip data: the portal token itself never
 * returns payslips through the exchange, only through the pre-existing
 * token self-view it already had.
 */
public record ContractorSessionExchangeResponse(
        String sessionToken,
        String contractorName,
        OffsetDateTime expiresAt) {
}
