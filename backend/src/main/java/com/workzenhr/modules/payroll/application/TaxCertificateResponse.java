package com.workzenhr.modules.payroll.application;

import java.time.LocalDateTime;

public record TaxCertificateResponse(String id, String employeeId, String financialYear, String formNumber, String status, String authenticationMethod, String signatoryName, String controlNumber, Boolean isDuplicate, Boolean annexureIByThisEmployer, String fileName, String mimeType, Integer sizeBytes, LocalDateTime tracesDownloadedAt, LocalDateTime authenticatedAt, LocalDateTime publishedAt, String supersedesId, String createdByEmail, LocalDateTime createdAt) {
}
