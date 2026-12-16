package com.workzenhr.modules.expenses.application;

import java.util.List;

/**
 * Port of TS {@code ExpenseActorContext}
 * ({@code services/expense-claim-dto.server.ts}): the tenant-scoped actor the
 * route handlers derive from the session and pass to every service call.
 *
 * <p>{@code employeeId} is {@code null} when the actor has no employee profile
 * (own-claim queries then match nothing). {@code permissions} holds the raw
 * permission strings the TS code checks, e.g. {@code expenses:request},
 * {@code expenses:read_all}, {@code expenses:approve}.
 */
public record ExpenseActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String employeeId,
        List<String> permissions) {

    public ExpenseActorContext {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }
}
