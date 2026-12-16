package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TdsChallanPatchRequest(String bsrCode, String bin, LocalDate depositDate, BigDecimal tdsAmount, BigDecimal interestAmount, BigDecimal feeAmount, String status, String note) {
}
