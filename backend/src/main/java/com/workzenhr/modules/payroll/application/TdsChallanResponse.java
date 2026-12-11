package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record TdsChallanResponse(String id, String financialYear, Integer quarter, String section, String challanSerial, String bsrCode, String bin, LocalDate depositDate, BigDecimal tdsAmount, BigDecimal interestAmount, BigDecimal feeAmount, String status, String note, LocalDateTime createdAt, LocalDateTime updatedAt) {
}
