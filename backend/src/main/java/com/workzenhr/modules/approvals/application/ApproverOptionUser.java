package com.workzenhr.modules.approvals.application;

/** One user option in the workflow editor picker ({@code ApproverOptions.users} element). */
public record ApproverOptionUser(String id, String email, String role) {
}
