package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Send one issued letter for signature (issue #116). The envelope itself is
 * the shared {@link DocumentSignatureService} record; this input only carries
 * what the letter dialog collects.
 */
public record LetterSignatureRequestInput(String message, List<SignatureSignerInput> signers) {

    public LetterSignatureRequestInput {
        signers = signers == null ? List.of() : List.copyOf(signers);
    }
}
