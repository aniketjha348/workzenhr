package com.workzenhr.modules.payroll.application;

public record SalaryComponentCreateRequest(String key, String name, String category, Boolean isTaxable, Boolean inPfWage, Boolean inEsiWage, Boolean inBonusWage, String defaultKind, Integer sortOrder, String glExpenseAccount, String glLiabilityAccount) {
}
