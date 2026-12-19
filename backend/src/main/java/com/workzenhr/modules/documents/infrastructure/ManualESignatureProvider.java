package com.workzenhr.modules.documents.infrastructure;

import com.workzenhr.modules.documents.application.ESignatureProvider;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Manual e-sign provider (issue #116): mints a local envelope id and does
 * nothing else. Signing and declining are recorded by HR through the UI, the
 * signed PDF is uploaded back into the register, and no email leaves the
 * system. Replace with a real provider adapter (DocuSign/Adobe/Zoho Sign)
 * when integration credentials exist; the envelope table does not change.
 */
@Component
public class ManualESignatureProvider implements ESignatureProvider {

    @Override
    public String providerName() {
        return "MANUAL";
    }

    @Override
    public String send(String tenantId, String subject, List<String> signerEmails) {
        return "MANUAL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
    }

    @Override
    public void voidEnvelope(String envelopeId) {
        // Nothing to cancel at a provider: the local record is the source of truth.
    }
}
