package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.platform.tenant.LoanAdvancePort;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payroll-module implementation of the lifecycle-owned F&amp;F port.
 * Sums outstanding principal on the employee's active ({@code APPROVED})
 * loans — the recoverable advance balance at exit. Pending, cancelled and
 * closed loans contribute nothing.
 */
@Component
@Transactional(readOnly = true)
public class LoanAdvancePortAdapter implements LoanAdvancePort {

    private final EmployeeLoanRepository employeeLoanRepository;

    public LoanAdvancePortAdapter(EmployeeLoanRepository employeeLoanRepository) {
        this.employeeLoanRepository = employeeLoanRepository;
    }

    @Override
    public BigDecimal outstandingAdvances(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = employeeLoanRepository.sumOutstandingApprovedByEmployee(tenantId, employeeId);
        return total == null ? BigDecimal.ZERO : total;
    }
}
