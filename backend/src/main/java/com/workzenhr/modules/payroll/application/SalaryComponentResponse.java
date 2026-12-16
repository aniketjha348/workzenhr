package com.workzenhr.modules.payroll.application;

import java.time.LocalDateTime;

public record SalaryComponentResponse(String id, String key, String name, String category, Boolean isTaxable, Boolean inPfWage, Boolean inEsiWage, Boolean inBonusWage, String defaultKind, Integer sortOrder, String glExpenseAccount, String glLiabilityAccount, LocalDateTime createdAt, LocalDateTime updatedAt) {
}
