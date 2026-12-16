package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.platform.tenant.SettlementPayslipExistencePort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payroll-owned adapter for {@link SettlementPayslipExistencePort}: the
 * converse PAY-N04 read (Wave T2). Delegates to
 * {@link PayslipRepository#existsForSettlementRunMonth} — payslips joined
 * to runs filtered on {@code run_type = 'FINAL_SETTLEMENT'}, period equal
 * to the LWD year/month, employee equal, and run status NOT IN
 * ({@code CANCELLED}, {@code REVERSED}). Blank/invalid inputs read as
 * "no settlement payslip" without touching the repository, mirroring
 * {@code ExitPayrollPortAdapter.hasPayslipForMonth}.
 */
@Component
@Transactional(readOnly = true)
public class SettlementPayslipExistenceAdapter implements SettlementPayslipExistencePort {

    private final PayslipRepository payslipRepository;

    public SettlementPayslipExistenceAdapter(PayslipRepository payslipRepository) {
        this.payslipRepository = payslipRepository;
    }

    @Override
    public boolean hasSettlementPayslip(String tenantId, String employeeId, int year, int month) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()
                || year <= 0 || month < 1 || month > 12) {
            return false;
        }
        return payslipRepository.existsForSettlementRunMonth(tenantId, employeeId, year, month);
    }
}
