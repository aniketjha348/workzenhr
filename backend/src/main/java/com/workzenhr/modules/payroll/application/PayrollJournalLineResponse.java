package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

public record PayrollJournalLineResponse(String id, String journalId, String accountCode,
                                         String accountName, BigDecimal debit, BigDecimal credit,
                                         String componentKey, String employeeId, Integer sortOrder) {
}
