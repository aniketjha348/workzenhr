package com.workzenhr.modules.payroll.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.workzenhr.modules.payroll.domain.PayrollRun;

public interface PayrollRunRepository extends JpaRepository<PayrollRun, String> {

    Page<PayrollRun> findByTenantIdOrderByPeriodYearDescPeriodMonthDesc(String tenantId, Pageable pageable);
    Page<PayrollRun> findByTenantIdAndStatusOrderByPeriodYearDescPeriodMonthDesc(String tenantId, String status, Pageable pageable);
    Optional<PayrollRun> findByTenantIdAndId(String tenantId, String id);
    /** Task 13: tenant-scoped batch load for payslip enrichment (never findAllById). */
    List<PayrollRun> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);
    /**
     * @deprecated Wave R1 (V19): a period may hold several runs (types/groups),
     * so this single-result finder can throw on multi-run periods. Kept for
     * source compatibility; use the list finder below and filter by
     * runType/payGroupId instead.
     */
    @Deprecated
    Optional<PayrollRun> findByTenantIdAndPeriodMonthAndPeriodYear(String tenantId, Integer periodMonth, Integer periodYear);

    /**
     * Serialises lifecycle transitions on one run: two concurrent
     * submit/approve/pay/reverse calls queue on the row instead of both
     * reading the same status and both passing the guard.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PayrollRun r where r.tenantId = :tenantId and r.id = :id")
    Optional<PayrollRun> lockByTenantIdAndId(@Param("tenantId") String tenantId, @Param("id") String id);

    List<PayrollRun> findByTenantIdAndPeriodMonthAndPeriodYearOrderByCreatedAtDesc(String tenantId, Integer periodMonth, Integer periodYear);
}
