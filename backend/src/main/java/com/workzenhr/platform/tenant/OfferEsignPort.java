package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Narrow bridge from the documents-owned e-sign flow to the lifecycle-owned
 * offer record (issue #116): the envelope lives in documents
 * ({@code document_signature_request}); the offer only mirrors its status,
 * provider envelope id and returned signed-PDF document id. Implemented by
 * lifecycle infrastructure so neither business module imports the other.
 */
public interface OfferEsignPort {

    /** Mirrored e-sign state on one offer; empty when the offer is unknown. */
    record OfferEsignState(String status, String envelopeId, String signedDocumentId) {
    }

    Optional<OfferEsignState> find(String tenantId, String offerId);

    /**
     * Mirrors envelope state onto the offer. {@code status} uses the offer's
     * own vocabulary (SENT, SIGNED, DECLINED); callers do not write VOIDED.
     * A missing offer is a silent no-op (best-effort mirror, like a webhook).
     */
    void update(String tenantId, String offerId, String status, String envelopeId, String signedDocumentId);
}
