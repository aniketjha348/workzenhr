package com.workzenhr.modules.payroll.infrastructure;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import com.workzenhr.modules.payroll.domain.PayrollArrearsLine;

/**
 * Arrears delta lines (V17). All reads are tenant-scoped; the double-pay
 * unique guards are partial indexes in the migration (see V17 header).
 * Deletes go through find + {@code deleteAllInBatch} (the facade's payslip
 * precedent) rather than derived deletes.
 */
public interface PayrollArrearsLineRepository extends JpaRepository<PayrollArrearsLine, String> {

    List<PayrollArrearsLine> findByTenantIdAndPayoutRunId(String tenantId, String payoutRunId);

    /**
     * Batch presence read for payslip lists (Wave BK follow-up): every line
     * whose payout run is in {@code payoutRunIds}, tenant-scoped. Callers
     * collapse the result to (payoutRunId, employeeId) keys so a whole page
     * costs one query instead of one per payslip.
     */
    List<PayrollArrearsLine> findByTenantIdAndPayoutRunIdIn(String tenantId, Collection<String> payoutRunIds);

    List<PayrollArrearsLine> findByTenantIdAndSourcePayslipId(String tenantId, String sourcePayslipId);

    List<PayrollArrearsLine> findByTenantIdAndEmployeeId(String tenantId, String employeeId);
}
