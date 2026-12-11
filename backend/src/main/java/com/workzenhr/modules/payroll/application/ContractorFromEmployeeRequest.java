package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * From-employee contractor create payload (Wave U3): only the
 * contractor-commercial terms are supplied by the caller; every
 * identity/bank/statutory fact is copied from the source employee via
 * {@code ContractorSourcePort} (see the port javadoc for the
 * sensitive-field trust argument). {@code payRateMonthly} and
 * {@code tdsSection} follow the direct-create rules (rate required and
 * &gt;= 0; section NONE / TECHNICAL_194J / PROFESSIONAL_194J, null -&gt;
 * NONE); {@code paymentMethod} null → BANK_TRANSFER;
 * {@code contractStart} null → the employee's joining date (parsed
 * defensively; unparseable/absent → open-ended), {@code contractEnd}
 * null → open-ended; {@code epfEnabled}/{@code esiEnabled} null → false.
 * {@code contractorCode} null/blank → auto-sequenced {@code CON-<n>}
 * (the employee-code generation pattern); a supplied code must be
 * tenant-unique exactly as on direct create.
 */
public record ContractorFromEmployeeRequest(
        String contractorCode,
        BigDecimal payRateMonthly,
        String tdsSection,
        String paymentMethod,
        LocalDate contractStart,
        LocalDate contractEnd,
        Boolean epfEnabled,
        Boolean esiEnabled) {
}
