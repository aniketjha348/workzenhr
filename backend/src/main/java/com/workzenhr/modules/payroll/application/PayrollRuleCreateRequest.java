package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;

public record PayrollRuleCreateRequest(String name, String config, LocalDate effectiveFrom) {
}
