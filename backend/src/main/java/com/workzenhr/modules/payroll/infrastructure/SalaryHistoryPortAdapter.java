package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.SalaryStructure;
import com.workzenhr.platform.tenant.EmployeeSalaryHistoryPort;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payroll-module implementation of the employees-detail salary-history port.
 * Reads the tenant's {@code payroll_salary_structures} rows for one employee,
 * newest {@code effectiveFrom} first, through the payroll-owned repository.
 */
@Component
@Transactional(readOnly = true)
public class SalaryHistoryPortAdapter implements EmployeeSalaryHistoryPort {

    private final SalaryStructureRepository salaryStructureRepository;

    public SalaryHistoryPortAdapter(SalaryStructureRepository salaryStructureRepository) {
        this.salaryStructureRepository = salaryStructureRepository;
    }

    @Override
    public List<SalaryStructureFact> salaryStructures(String tenantId, String employeeId) {
        if (tenantId == null || tenantId.isBlank() || employeeId == null || employeeId.isBlank()) {
            return List.of();
        }
        List<SalaryStructure> rows =
                salaryStructureRepository.findByTenantIdAndEmployeeIdOrderByEffectiveFromDesc(tenantId, employeeId);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<SalaryStructureFact> facts = new ArrayList<>(rows.size());
        for (SalaryStructure row : rows) {
            if (row == null) {
                continue;
            }
            facts.add(new SalaryStructureFact(
                    row.getId(),
                    row.getEmployeeId(),
                    row.getBasicMonthly(),
                    row.getHraMonthly(),
                    row.getOtherAllowancesMonthly(),
                    row.getVariablePayMonthly(),
                    row.getEffectiveFrom() == null ? null : row.getEffectiveFrom().toString(),
                    row.getNote(),
                    row.getCreatedAt() == null ? null : row.getCreatedAt().toString()));
        }
        return facts;
    }
}
