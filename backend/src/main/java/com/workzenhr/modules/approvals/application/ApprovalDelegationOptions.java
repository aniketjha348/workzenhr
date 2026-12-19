package com.workzenhr.modules.approvals.application;

import java.util.List;

/**
 * Payload of {@code GET /approvals/delegations/options}: the users a delegation
 * can be handed to and the module scopes the picker offers. Available to any
 * signed-in tenant user (a manager delegates without needing
 * {@code approvals:manage}); only id/email/role leaves the server.
 */
public record ApprovalDelegationOptions(List<ApproverOptionUser> users, List<ModuleOption> modules) {

    public ApprovalDelegationOptions {
        users = users == null ? List.of() : List.copyOf(users);
        modules = modules == null ? List.of() : List.copyOf(modules);
    }
}
