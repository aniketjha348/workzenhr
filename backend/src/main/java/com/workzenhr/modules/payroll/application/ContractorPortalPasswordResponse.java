package com.workzenhr.modules.payroll.application;

import java.time.OffsetDateTime;

/**
 * Result of HR setting a contractor's portal password (Wave W3/V35).
 * Deliberately carries NO password material: no raw password and no
 * BCrypt hash — only the contractor id and the instant the password
 * was set ({@code portal_password_set_at}). The hash itself is stored
 * server-side only ({@code payroll_contractor.portal_password_hash})
 * and is never serialised in any response, mirroring
 * {@code portalTokenHash}.
 */
public record ContractorPortalPasswordResponse(
        String contractorId,
        OffsetDateTime portalPasswordSetAt) {
}
