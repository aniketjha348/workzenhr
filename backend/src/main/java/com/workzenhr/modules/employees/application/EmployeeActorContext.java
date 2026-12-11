package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Mirror of TS {@code EmployeeActorContext} (employee-dto.server.ts), plus the
 * 3-field OrganizationActorContext subset (tenantId/actorEmail/actorRole)
 * which is contained in this record. Auth/tenant foundations must supply it:
 * controllers currently populate it from {@code X-Tenant-Id}/{@code X-Actor-*}
 * headers until the auth module exposes a principal adapter (no auth import
 * is allowed here — ids/strings only).
 *
 * @param employeeId nullable caller's own employee id (self guards)
 * @param permissions permission strings, e.g. {@code employees:read_salary}
 */
public record EmployeeActorContext(
        String tenantId,
        String actorEmail,
        String actorRole,
        String actorUserId,
        String employeeId,
        List<String> permissions) {

    public EmployeeActorContext {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }

    public boolean hasPermission(String permission) {
        // OWNER wildcard ("*") honoured like CurrentUserProvider routes —
        // without this, OWNER actors were rejected for salary/bank fields.
        return permissions.contains("*") || permissions.contains(permission);
    }
}
