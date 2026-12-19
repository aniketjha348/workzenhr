package com.workzenhr.modules.documents.application;

/**
 * Signer supplied when an envelope is sent (issue #116). Email is the future
 * provider delivery identity; the manual flow only records it.
 */
public record SignatureSignerInput(String name, String email) {
}
