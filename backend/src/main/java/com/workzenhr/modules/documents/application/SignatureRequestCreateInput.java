package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Send-for-signature input (issue #116). {@code subjectType} is DOCUMENT,
 * LETTER_REQUEST or OFFER and {@code subjectId} the matching record id;
 * {@code subject} is the envelope title shown to signers, {@code message}
 * optional context (max 1000), signers 1..10 with unique emails.
 */
public record SignatureRequestCreateInput(
        String subjectType,
        String subjectId,
        String subject,
        String message,
        List<SignatureSignerInput> signers) {

    public SignatureRequestCreateInput {
        signers = signers == null ? List.of() : List.copyOf(signers);
    }
}
