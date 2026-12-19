package com.workzenhr.modules.expenses.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.modules.expenses.domain.ExpensePolicy;
import com.workzenhr.modules.expenses.infrastructure.ExpenseClaimRepository;
import com.workzenhr.modules.expenses.infrastructure.ExpensePolicyRepository;
import com.workzenhr.platform.tenant.TenantAuditPort;
import com.workzenhr.platform.tenant.TenantDates;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Default {@link ExpensePolicyService}: tenant-scoped per-category policy rows
 * plus an entry-time check that sums the caller's committed claims for the
 * workspace business month/year.
 *
 * <p>Limits are advisory (the UI warns); only the receipt-mandatory toggle is
 * enforced, at submit. Grade/role-scoped limits are not modelled: the employee
 * grade is only reachable through the employees module's designation and no
 * foundation port exposes it (documented on {@link ExpensePolicy}).
 */
@Service
@Transactional(readOnly = true)
public class ExpensePolicyServiceImpl implements ExpensePolicyService {

    private static final String PERM_APPROVE = "expenses:approve";
    private static final String PERM_SETTINGS_MANAGE = "settings:manage";
    private static final List<String> COMMITTED_STATUSES = List.of(
            ExpenseClaim.STATUS_SUBMITTED, ExpenseClaim.STATUS_APPROVED, ExpenseClaim.STATUS_REIMBURSED);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000");

    private final ExpensePolicyRepository policyRepository;
    private final ExpenseClaimRepository claimRepository;
    private final TenantAuditPort tenantAuditPort;

    public ExpensePolicyServiceImpl(ExpensePolicyRepository policyRepository,
                                    ExpenseClaimRepository claimRepository,
                                    TenantAuditPort tenantAuditPort) {
        this.policyRepository = policyRepository;
        this.claimRepository = claimRepository;
        this.tenantAuditPort = tenantAuditPort;
    }

    @Override
    public ExpensePolicyListResponse listPolicies(ExpenseActorContext ctx) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        requireReadAccess(ctx);
        Map<String, ExpensePolicy> stored = new HashMap<>();
        for (ExpensePolicy policy : policyRepository.findByTenantIdOrderByCategory(tenantId)) {
            if (policy != null && policy.getCategory() != null) {
                stored.put(policy.getCategory(), policy);
            }
        }
        List<ExpensePolicyDTO> rows = new ArrayList<>();
        for (String category : ExpenseClaim.CATEGORIES) {
            ExpensePolicy policy = stored.get(category);
            rows.add(policy == null
                    ? new ExpensePolicyDTO(category, null, null, false, false)
                    : toDTO(policy));
        }
        return new ExpensePolicyListResponse(rows);
    }

    @Override
    @Transactional
    public ExpensePolicyDTO upsertPolicy(
            ExpenseActorContext ctx, String category, ExpensePolicyUpsertRequest body) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        if (!ExpenseClaimGuards.hasPermission(ctx, PERM_APPROVE)
                && !ExpenseClaimGuards.hasPermission(ctx, PERM_SETTINGS_MANAGE)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You do not have permission to change expense policies.");
        }
        String normalized = requireCategory(category);
        if (body == null) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400, "Policy details are required.");
        }
        BigDecimal monthly = body.monthlyLimit();
        BigDecimal annual = body.annualLimit();
        if (monthly != null && annual != null && monthly.compareTo(annual) > 0) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "The monthly limit cannot exceed the annual limit.");
        }

        ExpensePolicy policy = policyRepository.findByTenantIdAndCategory(tenantId, normalized)
                .orElseGet(() -> {
                    ExpensePolicy fresh = new ExpensePolicy();
                    fresh.setTenantId(tenantId);
                    fresh.setCategory(normalized);
                    return fresh;
                });
        policy.setMonthlyLimit(monthly);
        policy.setAnnualLimit(annual);
        if (body.receiptRequired() != null) {
            policy.setReceiptRequired(body.receiptRequired());
        }
        ExpensePolicy saved = policyRepository.save(policy);
        audit(ctx, saved);
        return toDTO(saved);
    }

    @Override
    public ExpensePolicyCheckResponse checkPolicy(
            ExpenseActorContext ctx, String category, BigDecimal amount) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        requireReadAccess(ctx);
        String normalized = requireCategory(category);
        BigDecimal checked = amount == null ? BigDecimal.ZERO : amount;
        if (checked.signum() < 0 || checked.compareTo(MAX_AMOUNT) > 0
                || checked.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Amount must be between 0 and 1000000 with at most 2 decimal places.");
        }

        ExpensePolicy policy = policyRepository.findByTenantIdAndCategory(tenantId, normalized).orElse(null);
        java.time.LocalDate today = TenantDates.today(tenantId);
        String monthPrefix = today.toString().substring(0, 7) + "%";
        String yearPrefix = today.toString().substring(0, 4) + "%";

        BigDecimal monthlySpent = BigDecimal.ZERO;
        BigDecimal annualSpent = BigDecimal.ZERO;
        if (ctx.employeeId() != null && !ctx.employeeId().isBlank()) {
            monthlySpent = ExpenseClaimGuards.valueOrZero(claimRepository.sumCommittedAmountForPeriod(
                    tenantId, ctx.employeeId(), normalized, COMMITTED_STATUSES, monthPrefix));
            annualSpent = ExpenseClaimGuards.valueOrZero(claimRepository.sumCommittedAmountForPeriod(
                    tenantId, ctx.employeeId(), normalized, COMMITTED_STATUSES, yearPrefix));
        }

        return new ExpensePolicyCheckResponse(
                normalized,
                checked,
                policy == null ? null : policy.getMonthlyLimit(),
                monthlySpent,
                policy == null ? null : policy.getAnnualLimit(),
                annualSpent,
                policy != null && policy.isReceiptRequired());
    }

    @Override
    public boolean receiptRequired(String tenantId, String category) {
        if (tenantId == null || tenantId.isBlank() || category == null || category.isBlank()) {
            return false;
        }
        return policyRepository.findByTenantIdAndCategory(tenantId, category)
                .map(ExpensePolicy::isReceiptRequired)
                .orElse(false);
    }

    @Override
    public void assertReceiptGate(ExpenseActorContext ctx, String category, boolean hasReceipt) {
        String tenantId = ExpenseClaimGuards.requireTenant(ctx);
        if (!hasReceipt && receiptRequired(tenantId, category)) {
            throw new BusinessException("RECEIPT_REQUIRED", 422,
                    "A receipt is required for " + category + " claims. Attach one before submitting.");
        }
    }

    private static ExpensePolicyDTO toDTO(ExpensePolicy policy) {
        return new ExpensePolicyDTO(
                policy.getCategory(), policy.getMonthlyLimit(), policy.getAnnualLimit(),
                policy.isReceiptRequired(), true);
    }

    private static void requireReadAccess(ExpenseActorContext ctx) {
        if (!ExpenseClaimGuards.hasPermission(ctx, "expenses:request")
                && !ExpenseClaimGuards.hasPermission(ctx, "expenses:read_all")
                && !ExpenseClaimGuards.hasPermission(ctx, PERM_APPROVE)) {
            throw new BusinessException(ErrorCodes.FORBIDDEN, 403,
                    "You do not have permission to view expense policies.");
        }
    }

    private static String requireCategory(String category) {
        String normalized = category == null ? null : category.trim().toUpperCase(Locale.ROOT);
        if (normalized == null || !ExpenseClaim.CATEGORIES.contains(normalized)) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Unknown expense category: " + category);
        }
        return normalized;
    }

    private void audit(ExpenseActorContext ctx, ExpensePolicy policy) {
        if (tenantAuditPort == null) {
            return;
        }
        try {
            tenantAuditPort.write(policy.getTenantId(), ctx.actorEmail(), ctx.actorRole(),
                    "expense.policy.updated", "EXPENSE_POLICY", policy.getId(),
                    "Expense policy updated for " + policy.getCategory(), null);
        } catch (RuntimeException ignored) {
            // Audit is best-effort; the policy write already persisted.
        }
    }
}
