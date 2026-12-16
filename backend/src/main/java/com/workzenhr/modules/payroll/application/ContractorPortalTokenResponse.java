package com.workzenhr.modules.payroll.application;

import java.time.OffsetDateTime;

/**
 * Result of minting/rotating a contractor portal token (Wave S2; expiry
 * since V30). {@code portalToken} is the RAW token and is returned exactly
 * once — only its SHA-256 hash is stored
 * ({@code payroll_contractor.portal_token_hash}, V25), so it cannot be
 * recovered later; re-minting burns the previous token and resets the
 * expiry to {@code portalTokenExpiresAt} (mint time +
 * {@code ContractorPortalTokens.PORTAL_TOKEN_TTL_DAYS} = 90 days).
 * Deliver it out-of-band (e.g. to {@code portalEmail}); the public
 * self-view presents it in the {@code X-Contractor-Token} header.
 */
public record ContractorPortalTokenResponse(
        String contractorId,
        String portalToken,
        OffsetDateTime portalTokenExpiresAt) {
}
