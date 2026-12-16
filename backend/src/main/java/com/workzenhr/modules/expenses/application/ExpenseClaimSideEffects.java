package com.workzenhr.modules.expenses.application;

import com.workzenhr.modules.expenses.domain.ExpenseClaim;
import com.workzenhr.platform.tenant.EmployeeNotification;
import com.workzenhr.platform.tenant.EmployeeNotificationPort;
import com.workzenhr.platform.tenant.TenantAuditPort;
import java.util.Locale;

/**
 * Best-effort claimant notification and tenant-audit dispatch for expense
 * claim decisions.
 *
 * <p>Extracted from {@link ExpenseClaimServiceImpl} without behaviour
 * change: the notification title/body wording, the {@code EXPENSE} type and
 * {@code #/app/expenses} link, the audit action/ entity/summary strings,
 * and the swallow-all-{@link RuntimeException} best-effort handling are
 * preserved verbatim. Plain (non-Spring, non-transactional) helper invoked
 * directly by the facade after the guarded transition has persisted, so
 * the facade's transaction and state-transition semantics are unchanged.
 * Either port may be {@code null} (legacy/unit-test constructors) — the
 * corresponding side effect is then skipped.
 */
final class ExpenseClaimSideEffects {

    private final EmployeeNotificationPort employeeNotificationPort;
    private final TenantAuditPort tenantAuditPort;

    ExpenseClaimSideEffects(EmployeeNotificationPort employeeNotificationPort,
                             TenantAuditPort tenantAuditPort) {
        this.employeeNotificationPort = employeeNotificationPort;
        this.tenantAuditPort = tenantAuditPort;
    }

    /** Best-effort claim-decision notification to the claimant's linked login. */
    void notifyClaimant(ExpenseActorContext ctx, ExpenseClaim claim, String status, String note) {
        if (employeeNotificationPort == null || claim.getEmployeeId() == null) {
            return;
        }
        String title = "Expense claim " + status.toLowerCase(Locale.ROOT);
        String body = "Your claim of " + claim.getAmount() + " was " + status.toLowerCase(Locale.ROOT)
                + (note == null || note.isBlank() ? "." : ": " + note);
        try {
            employeeNotificationPort.notifyEmployee(new EmployeeNotification(
                    ctx.tenantId(), claim.getEmployeeId(), title, body, "EXPENSE", "#/app/expenses"));
        } catch (RuntimeException ignored) {
            // Notification is best-effort; the decision already persisted.
        }
    }

    void audit(ExpenseActorContext ctx, String action, ExpenseClaim claim) {
        if (tenantAuditPort == null) {
            return;
        }
        try {
            tenantAuditPort.write(claim.getTenantId(), ctx.actorEmail(), ctx.actorRole(), action,
                    "EXPENSE_CLAIM", claim.getId(), "Expense claim " + action + " (" + claim.getAmount() + ")", null);
        } catch (RuntimeException ignored) {
            // Audit is best-effort.
        }
    }
}
