package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TaxProfileResponse(String id, String employeeId, String financialYear, String regime, BigDecimal rentPaidAnnual, Boolean metroCity, BigDecimal priorEmployerIncome, BigDecimal priorEmployerTds, BigDecimal otherIncome, BigDecimal housePropertyLoss, String declarations, String declarationStatus, LocalDateTime submittedAt, String submittedByEmail, String reviewedByEmail, LocalDateTime reviewedAt, String reviewNote, Boolean isSeniorSelf, Boolean isVerySeniorSelf, BigDecimal specialRateIncomeAnnual, LocalDateTime createdAt, LocalDateTime updatedAt) {
}
