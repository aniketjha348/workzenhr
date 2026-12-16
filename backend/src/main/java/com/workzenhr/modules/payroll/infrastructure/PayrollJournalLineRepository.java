package com.workzenhr.modules.payroll.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.PayrollJournalLine;

/**
 * Payroll GL journal lines (V21). Reads are tenant-scoped and ordered by
 * posting {@code sortOrder}; regeneration deletes through find +
 * {@code deleteAllInBatch} (the facade payslip/arrears precedent).
 */
public interface PayrollJournalLineRepository extends JpaRepository<PayrollJournalLine, String> {

    List<PayrollJournalLine> findByTenantIdAndJournalIdOrderBySortOrderAsc(String tenantId, String journalId);
}
