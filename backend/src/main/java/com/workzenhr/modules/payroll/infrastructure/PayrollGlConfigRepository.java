package com.workzenhr.modules.payroll.infrastructure;

import com.workzenhr.modules.payroll.domain.PayrollGlConfig;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Tenant payroll GL configuration (V29): at most one row per tenant
 * (tenant_id is the PK). {@code save} on an assigned-id entity merges, so
 * the service upserts by find-then-save inside one transaction.
 */
public interface PayrollGlConfigRepository extends JpaRepository<PayrollGlConfig, String> {

    Optional<PayrollGlConfig> findByTenantId(String tenantId);
}
