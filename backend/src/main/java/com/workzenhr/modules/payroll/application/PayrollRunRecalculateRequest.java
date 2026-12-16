package com.workzenhr.modules.payroll.application;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Recalculate request. {@code employeeLopDays} mirrors
 * {@link PayrollRunCreateRequest}: per-employee loss-of-pay days
 * (fractional, Wave AD) for the recomputation; employees absent from the
 * map get zero LOP (or the attendance feed value when present).
 */
public record PayrollRunRecalculateRequest(Boolean allowNegativeNet, Map<String, BigDecimal> employeeLopDays) {

    public PayrollRunRecalculateRequest(Boolean allowNegativeNet) {
        this(allowNegativeNet, null);
    }
}
