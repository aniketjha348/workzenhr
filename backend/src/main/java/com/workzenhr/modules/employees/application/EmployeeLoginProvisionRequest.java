package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

/**
 * POST /api/v1/tenant/employees/{id}/provision-login body: the initial
 * password and (optional) login role for an employee who has no login yet
 * (converted employees created without {@code createLogin}). A null/blank
 * role defaults to EMPLOYEE via {@link EmployeeLoginRules#resolveLoginRole};
 * password strength and the role whitelist are enforced in the service,
 * exactly as on the employee-create login path.
 */
public record EmployeeLoginProvisionRequest(
        @Size(max = 72) String password,
        String role) {
}
