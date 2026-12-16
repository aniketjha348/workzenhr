package com.workzenhr.platform.tenant;

import java.math.BigDecimal;

/**
 * Read-only full-and-final (F&amp;F) view of the employee's outstanding
 * salary advances / loans. Owned by the lifecycle module (F&amp;F settlement
 * computes the payout) and implemented inside the payroll module's
 * infrastructure package so the lifecycle module never imports payroll.
 *
 * <p>The implementor must return the tenant- and employee-scoped sum of
 * {@code outstanding_principal} for loans that are currently being repaid
 * ({@code APPROVED}) — the amount still recoverable at exit. Pending,
 * cancelled and closed loans contribute nothing. Missing/unknown employee or
 * no active loans returns {@link BigDecimal#ZERO} — never null and never
 * another tenant's data.</p>
 */
public interface LoanAdvancePort {

    /** Outstanding principal on active loans/advances for one employee (INR; never null). */
    BigDecimal outstandingAdvances(String tenantId, String employeeId);
}
