package com.workzenhr.modules.payroll.application;

public record TaxCertificateImportRequest(String employeeId, String financialYear, Boolean isDuplicate, Boolean annexureIByThisEmployer, String supersedesId, String fileName, String mimeType, Integer sizeBytes) {
}
