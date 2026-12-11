package com.workzenhr.modules.payroll.application;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PayrollRuleResponse(String id, Integer version, String name, String config, LocalDate effectiveFrom, Boolean isActive, LocalDateTime createdAt) {
}
