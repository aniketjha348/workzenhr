package com.workzenhr.platform.tenant;

import java.util.Optional;

/**
 * Read-only device-code -> employee resolution for modules that must map
 * external identifiers to Workzen employees without importing the employees
 * module (ArchUnit: business-to-business imports forbidden). Adapter lives
 * in employees infrastructure. All lookups are tenant-scoped and ignore
 * soft-deleted rows.
 *
 * <p>Used by biometric auto-mapping ("device employee code == Workzen
 * employee code" is only ever a per-tenant policy, never an assumption):
 * the caller decides whether a code match applies an event; this port only
 * answers "which live employee of this tenant carries this code".
 */
public interface EmployeeIdentificationPort {

    /** Live employee id carrying {@code employeeCode} in this tenant, empty when absent/cross-tenant/deleted. */
    Optional<String> findIdByTenantIdAndEmployeeCode(String tenantId, String employeeCode);
}
