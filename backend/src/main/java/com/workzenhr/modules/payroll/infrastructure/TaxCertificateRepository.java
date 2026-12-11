package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.TaxCertificate;

public interface TaxCertificateRepository extends JpaRepository<TaxCertificate, String> {

    List<TaxCertificate> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId);
    List<TaxCertificate> findByTenantIdAndFinancialYearAndStatusAndDeletedAtIsNull(String tenantId, String financialYear, String status);
    List<TaxCertificate> findByTenantIdAndEmployeeIdAndFinancialYearAndDeletedAtIsNull(String tenantId, String employeeId, String financialYear);
    List<TaxCertificate> findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String employeeId);
    List<TaxCertificate> findByTenantIdAndEmployeeIdAndFinancialYearAndStatusAndDeletedAtIsNull(String tenantId, String employeeId, String financialYear, String status);
    List<TaxCertificate> findByTenantIdAndEmployeeIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String employeeId, String status);
    List<TaxCertificate> findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String financialYear);
    List<TaxCertificate> findByTenantIdAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String status);
    Optional<TaxCertificate> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
    Optional<TaxCertificate> findFirstByTenantIdAndEmployeeIdAndFinancialYearAndStatusAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId, String employeeId, String financialYear, String status);
}
