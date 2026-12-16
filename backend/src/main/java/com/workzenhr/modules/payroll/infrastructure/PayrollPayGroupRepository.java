package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.PayrollPayGroup;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayrollPayGroupRepository extends JpaRepository<PayrollPayGroup, String> {

    List<PayrollPayGroup> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);

    Optional<PayrollPayGroup> findByTenantIdAndIdAndDeletedAtIsNull(String tenantId, String id);
}
