package com.workzenhr.modules.expenses.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.expenses.application.ExpenseActorContext;
import com.workzenhr.modules.expenses.application.ExpensePolicyCheckResponse;
import com.workzenhr.modules.expenses.application.ExpensePolicyDTO;
import com.workzenhr.modules.expenses.application.ExpensePolicyListResponse;
import com.workzenhr.modules.expenses.application.ExpensePolicyService;
import com.workzenhr.modules.expenses.application.ExpensePolicyUpsertRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * Expense policy administration and entry-time evaluation (issue #115).
 *
 * <pre>
 * GET /api/v1/tenant/expenses/policies                 any expense permission
 * GET /api/v1/tenant/expenses/policies/check           any expense permission
 * PUT /api/v1/tenant/expenses/policies/{category}      expenses:approve | settings:manage
 * </pre>
 *
 * <p>The actor context comes from the authenticated session. Limits are
 * advisory; the receipt-mandatory rule is enforced by the claim service on
 * submit, never at approval.
 */
@RestController
@RequestMapping("/api/v1/tenant/expenses/policies")
public class ExpensePolicyController {

    private final ExpensePolicyService expensePolicyService;
    private final CurrentUserProvider currentUserProvider;

    public ExpensePolicyController(ExpensePolicyService expensePolicyService,
                                   CurrentUserProvider currentUserProvider) {
        this.expensePolicyService = expensePolicyService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/expenses/policies — every category, configured or defaulted. */
    @GetMapping
    public ApiResponse<ExpensePolicyListResponse> listPolicies() {
        ExpenseActorContext ctx = ExpenseClaimController.context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(expensePolicyService.listPolicies(ctx));
    }

    /**
     * GET /api/v1/tenant/expenses/policies/check?category=FOOD&amount=250 —
     * limits, committed spend and the receipt rule for the inline wizard hint.
     */
    @GetMapping("/check")
    public ApiResponse<ExpensePolicyCheckResponse> checkPolicy(
            @RequestParam String category,
            @RequestParam(required = false) BigDecimal amount) {
        ExpenseActorContext ctx = ExpenseClaimController.context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(expensePolicyService.checkPolicy(ctx, category, amount));
    }

    /** PUT /api/v1/tenant/expenses/policies/{category} — upsert one category policy. */
    @PutMapping("/{category}")
    public ApiResponse<ExpensePolicyDTO> upsertPolicy(
            @PathVariable String category,
            @Valid @RequestBody ExpensePolicyUpsertRequest body) {
        ExpenseActorContext ctx = ExpenseClaimController.context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(expensePolicyService.upsertPolicy(ctx, category, body));
    }
}
