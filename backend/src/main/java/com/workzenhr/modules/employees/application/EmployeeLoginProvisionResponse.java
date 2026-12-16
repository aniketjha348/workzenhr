package com.workzenhr.modules.employees.application;

/**
 * Masked result of login provisioning: identifiers and role/status only —
 * never the password or its hash. {@code userId} is the created
 * {@code TenantUser} id (null only when a mocked save returns no row).
 */
public record EmployeeLoginProvisionResponse(
        String userId,
        String employeeId,
        String email,
        String role,
        String status) {
}
