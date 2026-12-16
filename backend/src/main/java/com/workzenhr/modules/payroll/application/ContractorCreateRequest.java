package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Contractor create payload (Wave R4). {@code tdsSection} is NONE /
 * TECHNICAL_194J / PROFESSIONAL_194J (§393 current law; null → NONE);
 * {@code tdsRateOverride} is a fraction (0.05 = 5%), null = section rate;
 * {@code paymentMethod} null → BANK_TRANSFER. {@code bankAccountNumber} is
 * stored server-side only — responses expose just the derived last-4.
 */
public record ContractorCreateRequest(
        String contractorCode,
        String name,
        String email,
        String phone,
        String pan,
        String bankAccountNumber,
        String bankIfsc,
        String bankName,
        BigDecimal payRateMonthly,
        String paymentMethod,
        String tdsSection,
        BigDecimal tdsRateOverride,
        Boolean epfEnabled,
        Boolean esiEnabled,
        String uan,
        String esiNumber,
        String departmentId,
        String designationId,
        String managerEmployeeId,
        LocalDate contractStart,
        LocalDate contractEnd,
        String portalEmail) {
}
