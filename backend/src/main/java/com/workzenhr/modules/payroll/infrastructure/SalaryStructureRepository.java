package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.SalaryStructure;

public interface SalaryStructureRepository extends JpaRepository<SalaryStructure, String> {

    List<SalaryStructure> findByTenantIdAndEmployeeIdOrderByEffectiveFromDesc(String tenantId, String employeeId);
    List<SalaryStructure> findByTenantIdOrderByEmployeeIdAscEffectiveFromDesc(String tenantId);
    Optional<SalaryStructure> findFirstByTenantIdAndEmployeeIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(String tenantId, String employeeId, java.time.LocalDate effectiveFrom);
}
