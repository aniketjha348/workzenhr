package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Employee self-service document vault (issue #116): what the employee owns
 * or signed, so it can be re-downloaded anytime. {@code documents} are the
 * register rows linked to the employee, {@code letters} their letter requests
 * (issued bodies included), {@code signatureRequests} envelopes where they are
 * the subject or a named signer.
 */
public record EmployeeDocumentVaultDTO(
        List<DocumentDTO> documents,
        List<LetterRequestDTO> letters,
        List<DocumentSignatureRequestDTO> signatureRequests) {

    public EmployeeDocumentVaultDTO {
        documents = documents == null ? List.of() : List.copyOf(documents);
        letters = letters == null ? List.of() : List.copyOf(letters);
        signatureRequests = signatureRequests == null ? List.of() : List.copyOf(signatureRequests);
    }
}
