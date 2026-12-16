package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.platform.tenant.ExitPayrollPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Payroll-owned adapter for {@link ExitPayrollPort}: the latest salary
 * structure effective on the last working date (basic + HRA + other
 * allowances + variable pay) and the PAY-N04 double-pay guard over
 * APPROVED/PAID runs.
 */
@Component
@Transactional(readOnly = true)
public class ExitPayrollPortAdapter implements ExitPayrollPort {

    private final SalaryStructureRepository structureRepository;
    private final PayslipRepository payslipRepository;

    public ExitPayrollPortAdapter(SalaryStructureRepository structureRepository,
                                  PayslipRepository payslipRepository) {
        this.structureRepository = structureRepository;
        this.payslipRepository = payslipRepository;
    }

    @Override
    public Optional<BigDecimal> salaryBase(String tenantId, String employeeId, String onDate) {
        if (tenantId == null || employeeId == null || onDate == null) {
            return Optional.empty();
        }
        final LocalDate effectiveOn;
        try {
            effectiveOn = LocalDate.parse(onDate.trim());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
        return structureRepository
                .findFirstByTenantIdAndEmployeeIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(
                        tenantId, employeeId, effectiveOn)
                .map(ExitPayrollPortAdapter::totalMonthly);
    }

    /** TS sum of the four monthly buckets (null buckets count as 0). */
    private static BigDecimal totalMonthly(SalaryStructure structure) {
        BigDecimal total = BigDecimal.ZERO;
        total = total.add(nvl(structure.getBasicMonthly()));
        total = total.add(nvl(structure.getHraMonthly()));
        total = total.add(nvl(structure.getOtherAllowancesMonthly()));
        total = total.add(nvl(structure.getVariablePayMonthly()));
        return total;
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    @Override
    public boolean hasPayslipForMonth(String tenantId, String employeeId, int year, int month) {
        if (tenantId == null || employeeId == null || year <= 0 || month <= 0) {
            return false;
        }
        return payslipRepository.existsForApprovedRunMonth(tenantId, employeeId, year, month);
    }
}
