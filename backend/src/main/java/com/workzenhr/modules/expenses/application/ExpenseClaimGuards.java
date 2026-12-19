package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.Set;

/**
 * Pure claim-state guards and input validation for expense claims.
 *
 * <p>Extracted from {@link ExpenseClaimServiceImpl} without behaviour
 * change: tenant/permission checks, amount and date validation (including
 * the 90-day window), create-request validation, and the action state
 * guards (owner-only submit/delete, self-approval block, per-action
 * status requirements) that plan a transition. Stateless and
 * non-transactional: this helper only throws or returns a transition plan;
 * the facade keeps the guarded repository transition, the transaction, and
 * all side effects, so it cannot alter transaction semantics.
 */
final class ExpenseClaimGuards {

    private static final Set<String> CATEGORIES = Set.copyOf(ExpenseClaim.CATEGORIES);

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000");
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private ExpenseClaimGuards() {
    }

    /** Normalized create fields after validation (date kept parsed for the window check). */
    record ValidatedCreate(String title, String category, LocalDate expenseDate) {
    }

    /** Planned guarded transition: expected/new status plus decision columns. */
    record TransitionPlan(String expectedStatus, String newStatus, String approverEmail,
                          String reviewNote, Instant decidedAt, Instant reimbursedAt) {
    }

    static String requireTenant(ExpenseActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Tenant context is required.");
        }
        return ctx.tenantId();
    }

    static boolean hasPermission(ExpenseActorContext ctx, String permission) {
        // OWNER/SUPER_ADMIN sessions carry the "*" wildcard (same rule as
        // CurrentUserProviderImpl) - without this an OWNER would be denied
        // workspace-wide expense actions.
        return ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    static BigDecimal valueOrZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    static boolean isOwner(ExpenseActorContext ctx, ExpenseClaim claim) {
        return ctx.employeeId() != null && ctx.employeeId().equals(claim.getEmployeeId());
    }

    static void requireEmployeeProfile(ExpenseActorContext ctx) {
        if (ctx.employeeId() == null || ctx.employeeId().isBlank()) {
            throw new BusinessException("NO_EMPLOYEE_PROFILE", 400,
                    "Your account is not linked to an employee profile.");
        }
    }

    /** Get-by-id access: owner, any read-all holder, or an approver for non-draft claims. */
    static void assertCanReadClaim(ExpenseActorContext ctx, ExpenseClaim claim,
                                    String permReadAll, String permApprove) {
        boolean canReadAll = hasPermission(ctx, permReadAll);
        boolean canApprove = hasPermission(ctx, permApprove)
                && !ExpenseClaim.STATUS_DRAFT.equals(claim.getStatus());
        if (!isOwner(ctx, claim) && !canReadAll && !canApprove) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You do not have access to this expense claim.");
        }
    }

    /** Validates create fields in the original order; {@code body} must be non-null. */
    static ValidatedCreate validateCreateRequest(CreateExpenseClaimRequest body) {
        return validateCreateRequest(body, LocalDate.now());
    }

    /** Same validation with the workspace's business date supplied (tenant timezone). */
    static ValidatedCreate validateCreateRequest(CreateExpenseClaimRequest body, LocalDate today) {
        String title = body.title() == null ? "" : body.title().trim();
        if (title.length() < 3 || title.length() > 120) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Title must be between 3 and 120 characters.");
        }
        String category = blankToNull(body.category());
        if (category == null) {
            category = ExpenseClaim.CATEGORY_OTHER;
        } else if (!CATEGORIES.contains(category)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Unknown expense category: " + category);
        }
        LocalDate expenseDate = parseCalendarDate(body.expenseDate());
        validateAmount(body.amount());
        if (body.description() != null && body.description().trim().length() > 500) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Description must be at most 500 characters.");
        }
        if (body.receiptName() != null && body.receiptName().trim().length() > 200) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Receipt name must be at most 200 characters.");
        }
        // TS window: expenseDate within [today - 90d, today] (future dates rejected).
        validateExpenseDateInWindow(expenseDate, today);
        return new ValidatedCreate(title, category, expenseDate);
    }

    /** Normalizes and validates the action verb; error messages use the raw action. */
    static String requireAction(ExpenseClaimActionRequest body) {
        if (body == null || body.action() == null || body.action().isBlank()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "An action is required.");
        }
        String action = body.action().trim().toLowerCase(Locale.ROOT);
        if (!action.equals("submit") && !action.equals("approve")
                && !action.equals("reject") && !action.equals("reimburse")) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Unknown expense claim action: " + body.action());
        }
        return action;
    }

    /** Segregation of duties: an approver must never decide their own claim. */
    static void assertNotSelfApproval(ExpenseActorContext ctx, String action, ExpenseClaim claim) {
        if (!"submit".equals(action) && ctx.employeeId() != null
                && ctx.employeeId().equals(claim.getEmployeeId())) {
            throw new BusinessException("SELF_APPROVAL", 403,
                    "You cannot approve or reimburse your own expense claim.");
        }
    }

    /**
     * Guards the per-action status/ownership rules and plans the decision
     * columns for the facade's guarded {@code transitionStatus} write.
     * {@code action} must already be normalized by {@link #requireAction}.
     */
    static TransitionPlan planTransition(
            ExpenseActorContext ctx, String action, ExpenseClaim claim, ExpenseClaimActionRequest body) {
        if (!"submit".equals(action) && !hasPermission(ctx, "expenses:approve")) {
            // SEC-02: deciding (approve/reject/reimburse) needs the approver
            // permission; expenses:request alone is only good for own claims.
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You do not have permission to decide expense claims.");
        }
        if ("submit".equals(action)) {
            if (ctx.employeeId() == null || !ctx.employeeId().equals(claim.getEmployeeId())) {
                throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                        "You can only submit your own expense claims.");
            }
            if (!ExpenseClaim.STATUS_DRAFT.equals(claim.getStatus())
                    && !ExpenseClaim.STATUS_REJECTED.equals(claim.getStatus())) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "Only draft claims can be submitted.");
            }
            // Re-validate the 90-day window at submit time (TS), against the
            // workspace's own business date.
            java.time.LocalDate today = com.workzenhr.platform.tenant.TenantDates.today(ctx.tenantId());
            validateExpenseDateInWindow(parseStoredDate(claim.getExpenseDate(), today), today);
            String expectedStatus = claim.getStatus();
            if (ExpenseClaim.STATUS_REJECTED.equals(expectedStatus)) {
                // Resubmission (master §3.8C): clear the prior decision.
                return new TransitionPlan(expectedStatus, ExpenseClaim.STATUS_SUBMITTED,
                        null, null, null, claim.getReimbursedAt());
            }
            // Submit preserves existing decision columns (normally all null).
            return new TransitionPlan(expectedStatus, ExpenseClaim.STATUS_SUBMITTED,
                    claim.getApproverEmail(), claim.getReviewNote(), claim.getDecidedAt(),
                    claim.getReimbursedAt());
        }
        if ("reimburse".equals(action)) {
            if (!ExpenseClaim.STATUS_APPROVED.equals(claim.getStatus())) {
                throw new BusinessException(ErrorCodes.CONFLICT, 409,
                        "Only approved claims can be reimbursed.");
            }
            return new TransitionPlan(ExpenseClaim.STATUS_APPROVED, ExpenseClaim.STATUS_REIMBURSED,
                    claim.getApproverEmail(), claim.getReviewNote(), claim.getDecidedAt(), Instant.now());
        }
        // approve / reject
        if (!ExpenseClaim.STATUS_SUBMITTED.equals(claim.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only submitted claims can be approved or rejected.");
        }
        return new TransitionPlan(ExpenseClaim.STATUS_SUBMITTED,
                "approve".equals(action) ? ExpenseClaim.STATUS_APPROVED : ExpenseClaim.STATUS_REJECTED,
                ctx.actorEmail(),
                body.reviewNote() == null ? null : body.reviewNote().trim(),
                Instant.now(), claim.getReimbursedAt());
    }

    /** Finance hand-off month: required when the claim is included in payroll. */
    static String requirePayrollMonth(String value) {
        String month = blankToNull(value);
        if (month == null || !month.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "A payroll month (YYYY-MM) is required when including the claim in payroll.");
        }
        return month;
    }

    /** Delete guards: owner-only, draft-only (the guarded write re-checks). */
    static void assertCanDelete(ExpenseActorContext ctx, ExpenseClaim claim) {
        if (ctx.employeeId() == null || !ctx.employeeId().equals(claim.getEmployeeId())) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You can only delete your own expense claims.");
        }
        if (!ExpenseClaim.STATUS_DRAFT.equals(claim.getStatus())) {
            throw new BusinessException(ErrorCodes.CONFLICT, 409,
                    "Only draft claims can be deleted.");
        }
    }

    static void validateAmount(BigDecimal amount) {
        if (amount == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Amount is required.");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Amount must be greater than zero.");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Amount must be at most 1000000.");
        }
        // At most 2 decimal places (paise); never round silently. Trailing
        // zeros carry no sub-paise precision (10.500 == 10.50).
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Amount must have at most 2 decimal places (paise).");
        }
    }

    /** Schema-level check: strict YYYY-MM-DD real calendar date (400 otherwise). */
    static LocalDate parseCalendarDate(String value) {
        if (value == null || !value.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Expected a valid YYYY-MM-DD date");
        }
        try {
            return LocalDate.parse(value, DATE_FORMAT);
        } catch (RuntimeException ex) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Expected a valid YYYY-MM-DD date");
        }
    }

    /** Stored dates are already validated; an unparsable one fails the window check. */
    static LocalDate parseStoredDate(String value) {
        return parseStoredDate(value, LocalDate.now());
    }

    static LocalDate parseStoredDate(String value, LocalDate today) {
        try {
            return LocalDate.parse(value, DATE_FORMAT);
        } catch (RuntimeException ex) {
            throw new BusinessException("INVALID_EXPENSE_DATE", 422,
                    "Expense date must be between " + today.minusDays(90) + " and " + today + ".");
        }
    }

    /** TS service rule: expenseDate within [today-90d, today] (422 otherwise). */
    static void validateExpenseDateInWindow(LocalDate expenseDate) {
        validateExpenseDateInWindow(expenseDate, LocalDate.now());
    }

    /** Same rule with the workspace's business date (tenant timezone) supplied. */
    static void validateExpenseDateInWindow(LocalDate expenseDate, LocalDate today) {
        LocalDate earliest = today.minusDays(90);
        if (expenseDate.isAfter(today) || expenseDate.isBefore(earliest)) {
            throw new BusinessException("INVALID_EXPENSE_DATE", 422,
                    "Expense date must be between " + earliest + " and " + today + ".");
        }
    }
}
