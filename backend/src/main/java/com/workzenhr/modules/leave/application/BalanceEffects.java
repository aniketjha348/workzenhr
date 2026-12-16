package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure balance/ledger row building for leave-request create/decide,
 * extracted from {@link LeaveRequestServiceImpl} without behaviour change:
 * the facade performs every repository read/write (inside its existing
 * transactions, in the original order); this class only constructs the
 * balance entities and ledger rows and computes the clamped
 * pending→used / release moves via {@link LeaveAccrualService} (the TS
 * {@code movePendingToUsed} / {@code releasePending} ports, whose clamping
 * is unchanged). Ledger semantics preserved verbatim: REQUESTED/PENDING on
 * create (reserve), the APPROVED pair (PENDING delta + USED delta) on
 * approve, and one REJECTED|CANCELLED/PENDING row carrying the actually
 * applied (clamped) delta on release.
 */
final class BalanceEffects {

    private BalanceEffects() {
    }

    /** Approve move plus its ledger pair (PENDING first, USED second). */
    record ApprovedEffect(PendingToUsedMove move, List<LeaveLedgerEntry> ledgerEntries) {
    }

    /** Release move plus its single ledger row. */
    record ReleaseEffect(PendingRelease release, LeaveLedgerEntry ledgerEntry) {
    }

    static String requestTypeId(LeaveRequest request) {
        if (request.getLeaveTypeId() != null) {
            return request.getLeaveTypeId();
        }
        LeaveType type = request.getLeaveType();
        return type == null ? null : type.getId();
    }

    static LeaveLedgerEntry newLedger(String tenantId, String employeeId, String leaveTypeId, Integer year,
                                      String bucket, BigDecimal days, String type, BigDecimal balanceAfter,
                                      String leaveRequestId, String note, String actorEmail) {
        LeaveLedgerEntry entry = new LeaveLedgerEntry();
        entry.setTenantId(tenantId);
        entry.setEmployeeId(employeeId);
        entry.setLeaveTypeId(leaveTypeId);
        entry.setYear(year);
        entry.setBucket(bucket);
        entry.setDays(days);
        entry.setType(type);
        entry.setBalanceAfter(balanceAfter);
        entry.setLeaveRequestId(leaveRequestId);
        entry.setNote(note);
        entry.setActorEmail(actorEmail);
        return entry;
    }

    /** REQUESTED/PENDING ledger rows for a newly reserved request, one per segment in order. */
    static List<LeaveLedgerEntry> requestedEntries(String tenantId, String employeeId, String leaveTypeId,
                                                   List<LeaveSegmentBuilder.PlannedSegment> reserved,
                                                   String leaveRequestId, String actorEmail) {
        List<LeaveLedgerEntry> entries = new ArrayList<>();
        for (LeaveSegmentBuilder.PlannedSegment segment : reserved) {
            entries.add(newLedger(tenantId, employeeId, leaveTypeId, segment.year(),
                    "PENDING", segment.days(), "REQUESTED", null,
                    leaveRequestId, segment.startDate() + " → " + segment.endDate(), actorEmail));
        }
        return entries;
    }

    /** Lazy-create balance for a create-reserve segment (zero counters, entitled = annualQuota). */
    static LeaveBalance newBalanceForCreate(String tenantId, String employeeId, LeaveType leaveType, Integer year) {
        LeaveBalance balance = new LeaveBalance();
        balance.setTenantId(tenantId);
        balance.setEmployeeId(employeeId);
        balance.setLeaveType(leaveType);
        balance.setYear(year);
        balance.setEntitled(BigDecimal.valueOf(
                leaveType.getAnnualQuota() == null ? 0 : leaveType.getAnnualQuota()));
        balance.setUsed(BigDecimal.ZERO);
        balance.setPending(BigDecimal.ZERO);
        balance.setCarriedForward(BigDecimal.ZERO);
        return balance;
    }

    /**
     * Drift-path balance for approve when no reserved row exists (TS):
     * zero counters, quota = type annualQuota; the type is linked when the
     * request carries it, otherwise the plain type id is stored. The
     * pending/used/carried values are applied by the facade from the move.
     */
    static LeaveBalance driftBalance(String tenantId, LeaveRequest request,
                                     String typeId, Integer year) {
        LeaveBalance balance = new LeaveBalance();
        balance.setTenantId(tenantId);
        balance.setEmployeeId(request.getEmployeeId());
        LeaveType type = request.getLeaveType();
        if (type != null) {
            balance.setLeaveType(type);
        } else {
            balance.setLeaveTypeId(typeId);
        }
        balance.setYear(year);
        balance.setEntitled(BigDecimal.valueOf(
                type == null || type.getAnnualQuota() == null ? 0 : type.getAnnualQuota()));
        return balance;
    }

    /** Approve effect for one segment: clamped move + APPROVED ledger pair (facade applies and persists). */
    static ApprovedEffect approvedEffect(LeaveAccrualService accrual, String tenantId, String employeeId,
                                         String typeId, LeaveSegmentBuilder.SegmentPart part,
                                         BigDecimal pending, BigDecimal used,
                                         String leaveRequestId, String actorEmail) {
        PendingToUsedMove move = accrual.movePendingToUsed(pending, used, part.days());
        List<LeaveLedgerEntry> entries = List.of(
                newLedger(tenantId, employeeId, typeId, part.year(),
                        "PENDING", move.pendingDelta(), "APPROVED",
                        move.nextPending(), leaveRequestId, null, actorEmail),
                newLedger(tenantId, employeeId, typeId, part.year(),
                        "USED", move.usedDelta(), "APPROVED",
                        move.nextUsed(), leaveRequestId, null, actorEmail));
        return new ApprovedEffect(move, entries);
    }

    /** Release effect for one segment: clamped release + REJECTED|CANCELLED ledger row (facade applies and persists). */
    static ReleaseEffect releaseEffect(LeaveAccrualService accrual, String tenantId, String employeeId,
                                       String typeId, LeaveSegmentBuilder.SegmentPart part, BigDecimal pending,
                                       String leaveRequestId, String ledgerType, String actorEmail) {
        PendingRelease release = accrual.releasePending(pending, part.days());
        LeaveLedgerEntry entry = newLedger(tenantId, employeeId, typeId, part.year(),
                "PENDING", release.ledgerDelta(), ledgerType,
                release.nextPending(), leaveRequestId, null, actorEmail);
        return new ReleaseEffect(release, entry);
    }

    /** Prior-year balance rows as carry-forward chain rows (null-safe, order preserved). */
    static List<CarryForwardChainRow> chainRows(List<LeaveBalance> rows) {
        List<CarryForwardChainRow> chain = new ArrayList<>();
        if (rows != null) {
            for (LeaveBalance row : rows) {
                if (row != null) {
                    chain.add(new CarryForwardChainRow(
                            row.getYear(), row.getEntitled(), row.getUsed(), row.getCarriedForward()));
                }
            }
        }
        return chain;
    }
}
