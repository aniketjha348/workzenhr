package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.TaxCertificate;

public interface TaxCertificateRepository extends JpaRepository<TaxCertificate, String> {

    List<TaxCertificate> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId);
    List<TaxCertificate> findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(String tenantId, String financialYear, String status);
    List<TaxCertificate> findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(String tenantId, String employeeId, String financialYear);
    Optional<TaxCertificate> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
    Optional<TaxCertificate> findFirstByTenantIdAndEmployeeIdAndFinancialYearAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String employeeId, String financialYear, String status);
}
