package com.workzenhr.platform.tenant;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only employee profile facts for modules that must render or template
 * employee data (letter body placeholders, list rows, documents) without
 * importing the employees module (ArchUnit: business-to-business imports are
 * forbidden; only the foundation {@code platform.*} packages are shared).
 *
 * <p>This is the richer sibling of {@link EmployeeDirectoryPort} (which stays
 * the minimal name+code lookup): the adapter lives in employees
 * infrastructure. Every read is tenant-scoped and ignores soft-deleted rows;
 * a missing/deleted/cross-tenant id returns {@link Optional#empty()} — callers
 * must degrade honestly (documented missing-value placeholder or {@code null}
 * DTO field), never fabricate data.
 */
public interface EmployeeProfilePort {

    /**
     * Employee profile facts. All fields except {@code id} are nullable when
     * the underlying column is null (the source employee row is real).
     */
    record EmployeeProfile(
            String id,
            String displayName,
            String employeeCode,
            String email,
            String designation,
            String departmentName,
            String joiningDate,
            String exitDate,
            String managerName,
            BigDecimal salaryMonthly,
            String employmentStatus) {
    }

    /** Profile for one employee, empty when absent, soft-deleted or from another tenant. */
    Optional<EmployeeProfile> profileById(String tenantId, String employeeId);

    /** Profiles for the given ids keyed by employee id (missing ids simply absent from the map). */
    Map<String, EmployeeProfile> profilesById(String tenantId, Iterable<String> employeeIds);
}
