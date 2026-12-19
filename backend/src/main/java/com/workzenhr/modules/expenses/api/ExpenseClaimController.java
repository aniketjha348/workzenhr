package com.workzenhr.modules.expenses.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.expenses.application.CreateExpenseClaimRequest;
import com.workzenhr.modules.expenses.application.DeleteExpenseClaimResponse;
import com.workzenhr.modules.expenses.application.ExpenseActorContext;
import com.workzenhr.modules.expenses.application.ExpenseClaimActionRequest;
import com.workzenhr.modules.expenses.application.ExpenseClaimListResponse;
import com.workzenhr.modules.expenses.application.ExpenseClaimResponse;
import com.workzenhr.modules.expenses.application.ExpenseClaimService;
import com.workzenhr.modules.expenses.application.ExpenseListQuery;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST port of {@code src/modules/expenses/api/expenses/route.ts} and
 * {@code .../expenses/[id]/route.ts} (re-exported by the thin stubs in
 * {@code src/app/api/v1/tenant/expenses/}). One method per TS route; every
 * method delegates to {@link ExpenseClaimService} and wraps the result in
 * {@link ApiResponse}.
 *
 * <p>The actor context now comes from the authenticated session (master prompt
 * §5.1/§8) — the {@code X-*} headers are no longer read, so tenant, role,
 * employee link and permissions cannot be supplied by the caller.
 *
 * <p>Route-level gates: list needs one of {@code expenses:request |
 * expenses:read_all | expenses:approve}; create and delete need
 * {@code expenses:request}; PATCH needs {@code expenses:request} (submit) or
 * {@code expenses:approve} (every other action), and the service keeps the
 * per-claim actor checks. Reads of a single claim stay with the service, which
 * applies owner/read_all/approver rules.
 */
@RestController
@RequestMapping("/api/v1/tenant/expenses")
public class ExpenseClaimController {

    private final ExpenseClaimService expenseClaimService;
    private final CurrentUserProvider currentUserProvider;

    public ExpenseClaimController(ExpenseClaimService expenseClaimService,
                                  CurrentUserProvider currentUserProvider) {
        this.expenseClaimService = expenseClaimService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/expenses — list mine/all with personal + workspace stats. */
    @GetMapping
    public ApiResponse<ExpenseClaimListResponse> listExpenseClaims(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        ExpenseActorContext ctx = context(
                currentUserProvider.requireTenantUser(),
                "expenses:request", "expenses:read_all", "expenses:approve");
        return ApiResponse.ok(expenseClaimService.listExpenseClaims(
                ctx, new ExpenseListQuery(scope, status, employeeId, page, pageSize)));
    }

    /** POST /api/v1/tenant/expenses — create a claim ({@code submit=false} keeps a draft). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ExpenseClaimResponse> createExpenseClaim(
            @Valid @RequestBody CreateExpenseClaimRequest body) {
        ExpenseActorContext ctx = context(currentUserProvider.requireTenantUser("expenses:request"));
        return ApiResponse.ok(new ExpenseClaimResponse(
                expenseClaimService.createExpenseClaim(ctx, body)));
    }

    /** GET /api/v1/tenant/expenses/{id} — single claim (owner / read_all / approver). */
    @GetMapping("/{id}")
    public ApiResponse<ExpenseClaimResponse> getExpenseClaim(@PathVariable String id) {
        ExpenseActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(new ExpenseClaimResponse(
                expenseClaimService.getExpenseClaim(ctx, id)));
    }

    /** PATCH /api/v1/tenant/expenses/{id} — submit / approve / reject / reimburse. */
    @PatchMapping("/{id}")
    public ApiResponse<ExpenseClaimResponse> applyExpenseClaimAction(
            @PathVariable String id,
            @Valid @RequestBody ExpenseClaimActionRequest body) {
        ExpenseActorContext ctx = context(
                currentUserProvider.requireTenantUser(), "expenses:request", "expenses:approve");
        return ApiResponse.ok(new ExpenseClaimResponse(
                expenseClaimService.applyExpenseClaimAction(ctx, id, body)));
    }

    /** DELETE /api/v1/tenant/expenses/{id} — owner removes their own DRAFT claim. */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteExpenseClaimResponse> deleteExpenseClaim(@PathVariable String id) {
        ExpenseActorContext ctx = context(currentUserProvider.requireTenantUser("expenses:request"));
        expenseClaimService.deleteExpenseClaim(ctx, id);
        return ApiResponse.ok(new DeleteExpenseClaimResponse(true));
    }

    static ExpenseActorContext context(CurrentUser user, String... anyOfPermissions) {
        if (anyOfPermissions.length > 0 && !holdsAny(user, anyOfPermissions)) {
            throw new BusinessException(
                    ErrorCodes.FORBIDDEN, 403, "You do not have permission to perform this action.");
        }
        return context(user);
    }

    static ExpenseActorContext context(CurrentUser user) {
        return new ExpenseActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.employeeId(),
                user.permissions() == null ? java.util.List.of() : user.permissions());
    }

    private static boolean holdsAny(CurrentUser user, String... permissions) {
        java.util.List<String> held = user.permissions() == null ? java.util.List.of() : user.permissions();
        if (held.contains("*")) {
            return true;
        }
        for (String permission : permissions) {
            if (held.contains(permission)) {
                return true;
            }
        }
        return false;
    }
}
