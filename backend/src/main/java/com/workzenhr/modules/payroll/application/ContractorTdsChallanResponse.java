package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** One contractor 26Q challan-register row (V30). */
public record ContractorTdsChallanResponse(
        String id,
        String fyLabel,
        Integer quarter,
        String challanSerial,
        String bsrCode,
        LocalDate challanDate,
        BigDecimal amount,
        BigDecimal interest,
        String paymentMethod,
        String createdBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
