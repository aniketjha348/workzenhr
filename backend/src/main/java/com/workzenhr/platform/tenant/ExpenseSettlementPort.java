package com.workzenhr.platform.tenant;

import java.math.BigDecimal;

/**
 * Read-only full-and-final (F&amp;F) view of the employee's outstanding
 * expense reimbursements. Owned by the lifecycle module (F&amp;F settlement
 * computes the payout) and implemented inside the expenses module's
 * infrastructure package so the lifecycle module never imports expenses.
 *
 * <p>The implementor must return the tenant- and employee-scoped sum of
 * expense claims that are approved but not yet reimbursed (the amount a
 * company still owes the employee at exit). A missing tenant/employee or a
 * tenant with no approved claims returns {@link BigDecimal#ZERO} — never
 * null and never another tenant's data.</p>
 */
public interface ExpenseSettlementPort {

    /** Approved-but-unpaid expense claims for one employee (INR; never null). */
    BigDecimal outstandingReimbursement(String tenantId, String employeeId);
}
