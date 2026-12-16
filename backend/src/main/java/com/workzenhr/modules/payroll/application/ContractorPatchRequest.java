package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Contractor patch payload (Wave R4): same shape as create; {@code null}
 * means "unchanged" (the SalaryComponent patch convention — a field cannot
 * be cleared to null through PATCH in this slice). Changing
 * {@code bankAccountNumber} re-derives {@code bankAccountLast4}.
 */
public record ContractorPatchRequest(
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
