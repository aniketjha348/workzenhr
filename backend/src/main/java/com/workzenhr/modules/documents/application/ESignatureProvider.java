package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * E-sign provider adapter port (issue #116). The manual provider is the only
 * implementation today: it mints a local envelope id and records state
 * without calling an external service, so the whole UI flow (send, signer
 * list, sign/decline, signed-PDF return) exists before a
 * DocuSign/Adobe/Zoho Sign adapter is plugged in behind this interface.
 */
public interface ESignatureProvider {

    /** Stable provider name stored on the envelope (e.g. {@code MANUAL}). */
    String providerName();

    /**
     * Hands the envelope to the provider and returns its envelope id.
     * Implementations must not leak signer emails or document content into
     * logs; a real adapter would upload the rendered PDF here.
     */
    String send(String tenantId, String subject, List<String> signerEmails);

    /** Best-effort cancellation of an envelope at the provider. */
    void voidEnvelope(String envelopeId);
}
