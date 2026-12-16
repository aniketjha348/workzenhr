package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.InvestmentProof;

public interface InvestmentProofRepository extends JpaRepository<InvestmentProof, String> {

    List<InvestmentProof> findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String employeeId, String financialYear);
    List<InvestmentProof> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId);
    List<InvestmentProof> findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String financialYear);
    List<InvestmentProof> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String employeeId);
    Optional<InvestmentProof> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
    /** Verified proofs for one FY (TS effectiveDeclarations override source). */
    List<InvestmentProof> findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(String tenantId, String financialYear, String status);
}
