package com.workzenhr.modules.payroll.application;

public record DeclarationReviewRequest(String employeeId, String financialYear, String decision, String note) {
}
