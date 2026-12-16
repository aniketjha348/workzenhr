package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Patch payload for a contractor 26Q challan (V30). Only non-null fields
 * apply (salary-challan patch precedent). The register identity —
 * {@code fyLabel}/{@code quarter}/{@code challanSerial} — is immutable
 * here: a mis-filed challan is deleted and re-recorded, so its serial
 * uniqueness is never re-litigated on update.
 */
public record ContractorTdsChallanPatchRequest(
        String bsrCode,
        LocalDate challanDate,
        BigDecimal amount,
        BigDecimal interest,
        String paymentMethod) {
}
