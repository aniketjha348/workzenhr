package com.workzenhr.modules.employees.application;

/**
 * Employee lifecycle — port of employee-lifecycle.service.server.ts +
 * employee-restore-reset.service.server.ts (interface only, no impl).
 * Guards (self, rank hierarchy, OWNER record, seat re-consumption, login
 * disable/session revocation) are implementation responsibilities; the
 * login/session side effects touch auth-owned TenantUser/Session by id.
 */
public interface EmployeeLifecycleService {

    /** POST /employees/[id]/status — activate | deactivate | exit | reinstate. */
    EmployeeDTO updateEmployeeStatus(EmployeeActorContext ctx, String id, EmployeeStatusActionRequest request);

    /** DELETE /employees/[id] — soft delete (row retained, login disabled). */
    EmployeeDTO deleteEmployee(EmployeeActorContext ctx, String id);

    /** POST /employees/[id]/restore — undo soft delete; restores pre-delete login status snapshot. */
    EmployeeDTO restoreEmployee(EmployeeActorContext ctx, String id);

    /** POST /employees/[id]/reset-password — issue temporary password for the linked login (auth-owned). */
    PasswordResetResponse resetEmployeePassword(EmployeeActorContext ctx, String id);
}
