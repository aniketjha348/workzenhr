package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

public record TdsReturnResponse(String financialYear, Integer quarter, BigDecimal totalTds, BigDecimal totalDeposited, BigDecimal difference, String format) {
}
