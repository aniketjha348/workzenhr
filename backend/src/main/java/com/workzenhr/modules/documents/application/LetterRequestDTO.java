package com.workzenhr.modules.documents.application;

/**
 * Port of {@code LetterRequestDTO} (types.ts). {@code status}: PENDING |
 * APPROVED | REJECTED | ISSUED. {@code employeeName}/{@code employeeCode}/
 * {@code templateName}/{@code kind}/{@code requiresApproval} are enrichment
 * from the employees and letter-template data, resolved by the service (the
 * TS mapper reads the joined employee/template rows). Timestamps are
 * ISO-8601 strings, as in TS.
 */
public record LetterRequestDTO(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String templateId,
        String templateName,
        String kind,
        Boolean requiresApproval,
        String status,
        String note,
        String decidedBy,
        String decidedAt,
        String reviewNote,
        String letterBody,
        String serialNumber,
        String issuedAt,
        String createdAt,
        String signatureStatus,
        String signatureRequestId,
        String signatureEnvelopeId) {

    /** Pre-#116 shape: no signature enrichment. */
    public LetterRequestDTO(String id, String employeeId, String employeeName, String employeeCode,
                            String templateId, String templateName, String kind, Boolean requiresApproval,
                            String status, String note, String decidedBy, String decidedAt, String reviewNote,
                            String letterBody, String serialNumber, String issuedAt, String createdAt) {
        this(id, employeeId, employeeName, employeeCode, templateId, templateName, kind, requiresApproval,
                status, note, decidedBy, decidedAt, reviewNote, letterBody, serialNumber, issuedAt, createdAt,
                null, null, null);
    }
}
