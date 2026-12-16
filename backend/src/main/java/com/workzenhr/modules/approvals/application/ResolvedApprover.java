package com.workzenhr.modules.approvals.application;

/** A resolved approver login. Mirrors {@code ResolvedApprover} in the TS guards service. */
public record ResolvedApprover(String userId, String email, String role) {
}
