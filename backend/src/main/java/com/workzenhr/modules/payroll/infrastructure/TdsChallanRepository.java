package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.TdsChallan;

public interface TdsChallanRepository extends JpaRepository<TdsChallan, String> {

    List<TdsChallan> findByTenantIdAndDeletedAtIsNullOrderByFinancialYearDescQuarterDesc(String tenantId);
    List<TdsChallan> findByTenantIdAndFinancialYearAndQuarterAndDeletedAtIsNull(String tenantId, String financialYear, Integer quarter);
    List<TdsChallan> findByTenantIdAndFinancialYearAndDeletedAtIsNullOrderByQuarterDesc(String tenantId, String financialYear);
    Optional<TdsChallan> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
    Optional<TdsChallan> findByTenantIdAndFinancialYearAndQuarterAndChallanSerialAndDeletedAtIsNull(String tenantId, String financialYear, Integer quarter, String challanSerial);
}
