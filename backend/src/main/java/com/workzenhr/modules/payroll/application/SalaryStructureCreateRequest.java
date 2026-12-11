package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SalaryStructureCreateRequest(String employeeId, BigDecimal basicMonthly, BigDecimal hraMonthly, BigDecimal otherAllowancesMonthly, BigDecimal variablePayMonthly, LocalDate effectiveFrom, String note, String templateId, BigDecimal ctcMonthly, Integer divisorWorkingDays) {

    /** Back-compat constructor (Wave AC): no template link, no explicit CTC. */
    public SalaryStructureCreateRequest(String employeeId, BigDecimal basicMonthly, BigDecimal hraMonthly, BigDecimal otherAllowancesMonthly, BigDecimal variablePayMonthly, LocalDate effectiveFrom, String note, String templateId, BigDecimal ctcMonthly) {
        this(employeeId, basicMonthly, hraMonthly, otherAllowancesMonthly, variablePayMonthly, effectiveFrom, note, templateId, ctcMonthly, null);
    }
}
