package com.workzenhr.modules.employees.application;

/** DELETE /organization/[kind]/[id] payload: {@code { ok: true }}. */
public record OrganizationDeleteResponse(boolean ok) {
}
