package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;

public record LoanSettleRequest(BigDecimal recoveredAmount, String note) {
}
