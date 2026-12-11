package com.workzenhr.modules.payroll.application;

import java.time.LocalDateTime;

/**
 * Tax certificate wire DTO. Task 13 (audit §7b H5):
 * {@code employeeName}/{@code employeeCode} (batch profile lookup; null when
 * no profile row exists) and {@code formLabel} (FY-derived in the mapper:
 * start year ≥2026 → "Form 130", else "Form 16"; malformed/null FY falls
 * back to "Form " + formNumber, else null) appended at the end. The 19-arg
 * compat constructor below delegates nulls so pre-existing call sites keep
 * compiling.
 */
public record TaxCertificateResponse(String id, String employeeId, String financialYear, String formNumber, String status, String authenticationMethod, String signatoryName, String controlNumber, Boolean isDuplicate, Boolean annexureIByThisEmployer, String fileName, String mimeType, Integer sizeBytes, LocalDateTime tracesDownloadedAt, LocalDateTime authenticatedAt, LocalDateTime publishedAt, String supersedesId, String createdByEmail, LocalDateTime createdAt, String employeeName, String employeeCode, String formLabel) {

    /** Compat constructor (pre-enrichment arity): name/code/formLabel default to null. */
    public TaxCertificateResponse(String id, String employeeId, String financialYear, String formNumber, String status, String authenticationMethod, String signatoryName, String controlNumber, Boolean isDuplicate, Boolean annexureIByThisEmployer, String fileName, String mimeType, Integer sizeBytes, LocalDateTime tracesDownloadedAt, LocalDateTime authenticatedAt, LocalDateTime publishedAt, String supersedesId, String createdByEmail, LocalDateTime createdAt) {
        this(id, employeeId, financialYear, formNumber, status, authenticationMethod, signatoryName, controlNumber, isDuplicate, annexureIByThisEmployer, fileName, mimeType, sizeBytes, tracesDownloadedAt, authenticatedAt, publishedAt, supersedesId, createdByEmail, createdAt, null, null, null);
    }
}
