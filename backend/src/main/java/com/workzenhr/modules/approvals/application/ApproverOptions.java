package com.workzenhr.modules.approvals.application;

import java.util.List;

/** Payload of {@code GET /approvers} ({@code ApproverOptions} in types.ts). */
public record ApproverOptions(List<ApproverOptionUser> users, List<ModuleOption> roles) {
}
