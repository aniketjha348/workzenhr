package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.util.List;

public record BankAdviceSummaryResponse(BigDecimal total, Integer count, List<String> skipped) {
}
