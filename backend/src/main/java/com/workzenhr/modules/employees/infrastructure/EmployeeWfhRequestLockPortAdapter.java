package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.platform.tenant.EmployeeWfhRequestLockPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Employees-owned adapter for the attendance module's WFH allowance lock.
 * The repository's PESSIMISTIC_WRITE lock participates in the caller's
 * transaction and is released only when that transaction completes.
 */
@Component
public class EmployeeWfhRequestLockPortAdapter implements EmployeeWfhRequestLockPort {

    private final EmployeeRepository employeeRepository;

    public EmployeeWfhRequestLockPortAdapter(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockEmployeeForWfhRequest(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return false;
        }
        return employeeRepository.lockForWfhRequest(tenantId, employeeId).isPresent();
    }
}
