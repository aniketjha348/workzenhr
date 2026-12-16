package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.domain.LeaveBalance;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Port of {@code repositories/leave-balance.repository.server.ts}
 * (year list with optional single-employee target, previous-year
 * carry-forward lookup). TS orders by joined employee firstName /
 * leaveType name - Employee is another module, so ordering here is by
 * employeeId/leaveTypeId for now (cross-module TODO, see leave.md).
 * The transactional lazy-create + row-lock flows must not use this
 * global-client repo mid-transaction (same invariant as TS).
 */
public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, String> {

    List<LeaveBalance> findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc(
            String tenantId, Integer year);

    List<LeaveBalance> findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
            String tenantId, Integer year, String employeeId);

    /** @@unique([tenantId, employeeId, leaveTypeId, year]) lookup. */
    Optional<LeaveBalance> findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYear(
            String tenantId, String employeeId, String leaveTypeId, Integer year);

    /**
     * Write-path lookup that locks the balance row ({@code SELECT ... FOR UPDATE})
     * so concurrent leave requests against the same (employee, type, year) are
     * serialized: the second request re-reads the pending/used values the first
     * one committed, instead of overwriting them (lost update / overdraw).
     *
     * <p>Must be called only inside a writable transaction — the request create,
     * decide and accrual paths all are. Each row read waits at most
     * {@code innodb/postgres lock timeout}; callers must not also take an
     * advisory lock with a different key order.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from LeaveBalance b where b.tenantId = :tenantId "
            + "and b.employeeId = :employeeId and b.leaveTypeId = :leaveTypeId and b.year = :year")
    Optional<LeaveBalance> findForUpdate(@Param("tenantId") String tenantId,
                                         @Param("employeeId") String employeeId,
                                         @Param("leaveTypeId") String leaveTypeId,
                                         @Param("year") Integer year);

    /** Carry-forward chain rows for one (employee, type) across years. */
    List<LeaveBalance> findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearInOrderByYearDesc(
            String tenantId, String employeeId, String leaveTypeId, Collection<Integer> years);

    /** Carry-forward source rows for the types present in one year's list. */
    List<LeaveBalance> findByTenantIdAndYearAndEmployeeIdAndLeaveTypeIdIn(
            String tenantId, Integer year, String employeeId, Collection<String> leaveTypeIds);
}
