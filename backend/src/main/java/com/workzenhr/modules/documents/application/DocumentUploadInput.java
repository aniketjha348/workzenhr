package com.workzenhr.modules.documents.application;

/**
 * Port of {@code DocumentUploadSchema} (validators/document.schema.ts) —
 * the multipart form fields other than the file itself:
 * name trimmed 1..160; category one of OFFER_LETTER/CONTRACT/CERTIFICATE/
 * POLICY/ID_PROOF/OTHER; visibility ALL/HR/PAYROLL/MANAGERS (secure default
 * HR); expiresAt a calendar-valid {@code YYYY-MM-DD} or null.
 */
public record DocumentUploadInput(
        String name, String category, String employeeId, String visibility, String expiresAt) {
}
