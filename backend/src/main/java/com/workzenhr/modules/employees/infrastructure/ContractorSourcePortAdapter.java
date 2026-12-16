package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.ContractorSourcePort;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Employees-owned adapter for {@link ContractorSourcePort}: copies the
 * identity/bank/statutory facts payroll needs to create a contractor
 * from an employee (Wave U3) without payroll importing this module.
 *
 * <p>Tenant-scoped and live-only: a blank tenant/employee id, an unknown
 * id, a foreign-tenant id and a soft-deleted row all answer
 * {@link Optional#empty()} — the caller cannot distinguish those cases
 * (no cross-tenant existence leak). Employment status is NOT filtered:
 * an EXITED employee may legitimately be re-engaged as a contractor, so
 * "live" here means only not soft-deleted, mirroring
 * {@code EmployeePayrollProfilePortAdapter}.</p>
 *
 * <p>Sensitive fields (PAN, full bank account number, UAN, ESI number)
 * are carried at full value by design — see the port javadoc for the
 * trust argument. Every mapped field is trimmed-or-null: a blank
 * employee column stays null rather than failing the copy.</p>
 */
@Component
public class ContractorSourcePortAdapter implements ContractorSourcePort {

    private final EmployeeRepository employeeRepository;

    public ContractorSourcePortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    public Optional<ContractorSourceFacts> fetch(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return Optional.empty();
        }
        return employeeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(employeeId.trim(), tenantId.trim())
                .map(employee -> new ContractorSourceFacts(
                        fullName(employee),
                        trimmedOrNull(employee.getEmail()),
                        trimmedOrNull(employee.getPhone()),
                        trimmedOrNull(employee.getPan()),
                        trimmedOrNull(employee.getUan()),
                        trimmedOrNull(employee.getEsiNumber()),
                        trimmedOrNull(employee.getBankAccountNumber()),
                        trimmedOrNull(employee.getIfscCode()),
                        trimmedOrNull(employee.getBankName()),
                        trimmedOrNull(employee.getDepartmentId()),
                        trimmedOrNull(employee.getDesignationId()),
                        trimmedOrNull(employee.getManagerId()),
                        trimmedOrNull(employee.getEmploymentType()),
                        trimmedOrNull(employee.getJoiningDate())));
    }

    /** Trimmed value, or null when blank/absent. */
    private static String trimmedOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /** First + last name joined with a single space; null when both parts are blank. */
    private static String fullName(Employee employee) {
        String first = employee.getFirstName() == null ? "" : employee.getFirstName().trim();
        String last = employee.getLastName() == null ? "" : employee.getLastName().trim();
        String joined = (first + " " + last).trim();
        return joined.isEmpty() ? null : joined;
    }
}
