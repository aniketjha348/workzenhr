package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeShiftAssignmentPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Employees-owned adapter for {@link EmployeeShiftAssignmentPort}: the only
 * place {@code Employee.shiftId} is written. The attendance module owns the
 * shift rules (the shift must exist and be live in the same tenant) and calls
 * this port after validating; here we re-read the live employee under the same
 * tenant and ignore soft-deleted rows.
 */
@Component
@Transactional
public class EmployeeShiftAssignmentPortAdapter implements EmployeeShiftAssignmentPort {

    private final EmployeeRepository employeeRepository;

    public EmployeeShiftAssignmentPortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    public void assignShift(EmployeeShiftAssignment assignment) {
        if (assignment == null
                || assignment.tenantId() == null || assignment.tenantId().isBlank()
                || assignment.employeeId() == null || assignment.employeeId().isBlank()) {
            throw new BusinessException("NOT_FOUND", 404, "Employee not found.");
        }
        Employee employee = employeeRepository
                .findByIdAndTenantIdAndDeletedAtIsNull(assignment.employeeId(), assignment.tenantId())
                .orElseThrow(() -> new BusinessException("NOT_FOUND", 404, "Employee not found."));
        if ("EXITED".equals(employee.getEmploymentStatus())) {
            throw new BusinessException("VALIDATION_FAILED", 400, "Cannot assign a shift to an exited employee.");
        }
        employee.setShiftId(assignment.shiftId());
        employee.setUpdatedAt(Instant.now());
        employeeRepository.save(employee);
    }
}
