package com.workzenhr.modules.expenses.infrastructure;

import com.workzenhr.modules.expenses.domain.ExpensePolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Tenant-scoped policy rows for the expenses module (issue #115). One row per
 * (tenant, category); callers treat an absent row as "no limits, receipt
 * optional" instead of materialising defaults.
 */
public interface ExpensePolicyRepository extends JpaRepository<ExpensePolicy, String> {

    Optional<ExpensePolicy> findByTenantIdAndCategory(String tenantId, String category);

    List<ExpensePolicy> findByTenantIdOrderByCategory(String tenantId);
}
