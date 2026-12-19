package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * E-sign envelope view (issue #116). {@code status}: SENT | SIGNED |
 * DECLINED | VOIDED; {@code subjectType}: DOCUMENT | LETTER_REQUEST | OFFER.
 * {@code envelopeId} comes from the provider adapter (the manual provider
 * mints one), {@code signedDocumentId} from the signed-PDF return.
 */
public record DocumentSignatureRequestDTO(
        String id,
        String subjectType,
        String subjectId,
        String documentId,
        String letterRequestId,
        String offerId,
        String provider,
        String envelopeId,
        String status,
        String subject,
        String message,
        String createdBy,
        String sentAt,
        String completedAt,
        String signedDocumentId,
        String createdAt,
        String updatedAt,
        List<DocumentSignatureSignerDTO> signers) {

    public DocumentSignatureRequestDTO {
        signers = signers == null ? List.of() : List.copyOf(signers);
    }
}
