package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Append-only leave ledger reads (TS writes entries inside the
 * create/decide transactions; history is reconstructable per
 * employee + type + leave year).
 */
public interface LeaveLedgerEntryRepository extends JpaRepository<LeaveLedgerEntry, String> {

    List<LeaveLedgerEntry> findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearOrderByCreatedAtAsc(
            String tenantId, String employeeId, String leaveTypeId, Integer year);

    List<LeaveLedgerEntry> findByTenantIdAndLeaveRequestIdOrderByCreatedAtAsc(
            String tenantId, String leaveRequestId);

    /**
     * Accrual dedupe (TS daily-ops stamp): true when an entry already exists
     * for this employee/type with the given type and period note
     * ({@code ACCRUAL:YYYY-MM}). Added for LeaveAccrualServiceImpl posting.
     */
    boolean existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
            String tenantId, String employeeId, String leaveTypeId, String type, String note);
}
