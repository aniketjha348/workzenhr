package com.workzenhr.modules.expenses.application;

import java.math.BigDecimal;

/**
 * Expense policy administration and entry-time evaluation (issue #115).
 *
 * <p>Policies are tenant-wide per category (grade/role scoping is documented
 * as not modelled yet in {@code ExpensePolicy}). Reading needs any expense
 * permission; changing a policy needs {@code expenses:approve} or
 * {@code settings:manage}. Limits only warn; the receipt-mandatory toggle is
 * the one policy rule the backend enforces (on submit).
 */
public interface ExpensePolicyService {

    /** Every category in canonical order, defaulted when no row is stored. */
    ExpensePolicyListResponse listPolicies(ExpenseActorContext ctx);

    /** Creates or replaces one category's policy. */
    ExpensePolicyDTO upsertPolicy(ExpenseActorContext ctx, String category, ExpensePolicyUpsertRequest body);

    /** Limits, committed spend (month/year) and the receipt rule for a prospective claim. */
    ExpensePolicyCheckResponse checkPolicy(ExpenseActorContext ctx, String category, BigDecimal amount);

    /** True when the tenant's policy for {@code category} makes a receipt mandatory. */
    boolean receiptRequired(String tenantId, String category);

    /**
     * Submit-time receipt gate: a category with a mandatory receipt cannot be
     * submitted without one (422 {@code RECEIPT_REQUIRED}). Over-limit amounts
     * are deliberately never rejected here.
     */
    void assertReceiptGate(ExpenseActorContext ctx, String category, boolean hasReceipt);
}
