package com.workzenhr.modules.documents.application;

/**
 * Signature state transition (issue #116). {@code action}: SIGN | DECLINE |
 * VOID. {@code signerEmail} optionally targets a signer (defaults to the next
 * pending signer in order); {@code note} is reserved for the provider adapter.
 */
public record SignatureRequestActionInput(String action, String signerEmail, String note) {
}
