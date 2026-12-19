package com.workzenhr.modules.documents.application;

/** One signer row on a signature envelope (issue #116). */
public record DocumentSignatureSignerDTO(
        String id,
        String signerName,
        String signerEmail,
        Integer signerOrder,
        String status,
        String signedAt) {
}
