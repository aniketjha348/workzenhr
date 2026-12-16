package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.PayrollRule;

public interface PayrollRuleRepository extends JpaRepository<PayrollRule, String> {

    List<PayrollRule> findByTenantIdOrderByVersionDesc(String tenantId);
    /** All tenant rules newest-effective first (TS snapshot: latest effectiveFrom on/before period start, earliest fallback). */
    List<PayrollRule> findByTenantIdOrderByEffectiveFromDescVersionDesc(String tenantId);
    Optional<PayrollRule> findByTenantIdAndVersion(String tenantId, Integer version);
    Optional<PayrollRule> findFirstByTenantIdAndIsActiveTrueOrderByVersionDesc(String tenantId);
}
