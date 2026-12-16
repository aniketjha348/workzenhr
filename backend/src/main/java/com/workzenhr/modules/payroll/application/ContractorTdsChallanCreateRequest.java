package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Record-one-challan payload for the contractor 26Q register (V30).
 * {@code fyLabel} is the financial-year label ({@code 2026-27}) and
 * {@code quarter} the FY quarter 1–4 (Q1 Apr–Jun … Q4 Jan–Mar); the pair
 * with {@code challanSerial} is unique per tenant among live rows (409 on
 * duplicate). {@code amount} is the TDS principal (required, ≥ 0);
 * {@code interest} defaults to 0 when null. {@code bsrCode},
 * {@code challanDate} and {@code paymentMethod} are optional as recorded.
 */
public record ContractorTdsChallanCreateRequest(
        String fyLabel,
        Integer quarter,
        String challanSerial,
        String bsrCode,
        LocalDate challanDate,
        BigDecimal amount,
        BigDecimal interest,
        String paymentMethod) {
}
