package com.workzenhr.modules.expenses.application;

import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.platform.tenant.EmployeeProfilePort;

/**
 * Pure mapping between expense claim entities and DTOs / new claims.
 *
 * <p>Extracted from {@link ExpenseClaimServiceImpl} without behaviour
 * change. Stateless and non-transactional — the facade owns the
 * repository save and the transaction.
 */
final class ExpenseClaimMapper {

    private ExpenseClaimMapper() {
    }

    /** employeeName/employeeCode come from the caller's employees-module profile lookup (null when unknown). */
    static ExpenseClaimDTO toDTO(ExpenseClaim c) {
        return toDTO(c, null, null, null);
    }

    static ExpenseClaimDTO toDTO(ExpenseClaim c, EmployeeProfilePort.EmployeeProfile profile) {
        return toDTO(c, null, null, profile);
    }

    /** Same mapping plus approval-chain progress (intermediate decision response). */
    static ExpenseClaimDTO toDTO(ExpenseClaim c, Boolean pendingApproval, Integer nextLevel) {
        return toDTO(c, pendingApproval, nextLevel, null);
    }

    static ExpenseClaimDTO toDTO(ExpenseClaim c, Boolean pendingApproval, Integer nextLevel,
                                 EmployeeProfilePort.EmployeeProfile profile) {
        String employeeName = profile == null || profile.displayName() == null || profile.displayName().isBlank()
                ? null : profile.displayName();
        return new ExpenseClaimDTO(
                c.getId(),
                c.getEmployeeId(),
                employeeName,
                profile == null ? null : profile.employeeCode(),
                c.getTitle(),
                c.getCategory(),
                c.getExpenseDate(),
                c.getAmount(),
                c.getDescription(),
                c.getReceiptName(),
                c.getStatus(),
                c.getApproverEmail(),
                c.getReviewNote(),
                c.getDecidedAt(),
                c.getReimbursedAt(),
                c.getCreatedAt(),
                pendingApproval,
                nextLevel,
                c.getSubmittedAt(),
                c.getReceiptKey() != null && !c.getReceiptKey().isBlank(),
                c.getReceiptMime(),
                c.getReceiptSize(),
                c.isIncludeInPayroll(),
                c.getPayrollMonth());
    }

    /**
     * Builds a new claim from a validated create request. {@code title} and
     * {@code category} come from {@link ExpenseClaimGuards.ValidatedCreate};
     * description/receiptName are trimmed-or-null and {@code receiptName}
     * stays the ≤200-char string (not a file), exactly as before.
     */
    static ExpenseClaim newClaim(String tenantId, String employeeId, CreateExpenseClaimRequest body,
                                  String title, String category) {
        ExpenseClaim claim = new ExpenseClaim();
        claim.setTenantId(tenantId);
        claim.setEmployeeId(employeeId);
        claim.setTitle(title);
        claim.setCategory(category);
        claim.setExpenseDate(body.expenseDate());
        claim.setAmount(body.amount());
        claim.setDescription(body.description() == null ? null : body.description().trim());
        claim.setReceiptName(body.receiptName() == null ? null : body.receiptName().trim());
        claim.setStatus(Boolean.FALSE.equals(body.submit())
                ? ExpenseClaim.STATUS_DRAFT : ExpenseClaim.STATUS_SUBMITTED);
        return claim;
    }
}
