package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure accrual-posting decisions extracted mechanically from
 * {@link LeaveAccrualServiceImpl}: eligible-type filtering, balance keying,
 * already-accrued sums, dedupe period keys, accrual-input assembly and
 * ACCRUAL ledger-row building. No repository access, no transactions — the
 * facade fetches facts/balances/ledger rows (including the V16 eligibility
 * gate and dedupe re-checks) and persists what this helper builds.
 */
final class LeaveAccrualPostingSupport {

    /** Types with a positive accrual amount (facade already filtered by model). */
    List<LeaveType> eligibleTypes(List<LeaveType> types) {
        List<LeaveType> eligible = new ArrayList<>();
        for (LeaveType t : types) {
            if (t != null && t.getAccrualAmount() != null && t.getAccrualAmount().signum() > 0) {
                eligible.add(t);
            }
        }
        return eligible;
    }

    List<String> typeIds(List<LeaveType> types) {
        List<String> typeIds = new ArrayList<>();
        for (LeaveType t : types) {
            typeIds.add(t.getId());
        }
        return typeIds;
    }

    /** Key = employeeId + ":" + leaveTypeId, for balances of the given types. */
    Map<String, LeaveBalance> balanceByKey(List<LeaveBalance> yearBalances, List<String> typeIds) {
        Map<String, LeaveBalance> balanceByKey = new LinkedHashMap<>();
        if (yearBalances != null) {
            for (LeaveBalance b : yearBalances) {
                String bid = b == null ? null : balanceTypeId(b);
                if (b != null && b.getEmployeeId() != null && bid != null && typeIds.contains(bid)) {
                    balanceByKey.put(b.getEmployeeId() + ":" + bid, b);
                }
            }
        }
        return balanceByKey;
    }

    Set<String> employeeIds(Collection<LeaveBalance> balances) {
        Set<String> employeeIds = new HashSet<>();
        for (LeaveBalance b : balances) {
            if (b.getEmployeeId() != null) {
                employeeIds.add(b.getEmployeeId());
            }
        }
        return employeeIds;
    }

    /** Dedupe stamp for the month containing {@code today} (YYYY-MM-DD). */
    String periodKey(String today) {
        return "ACCRUAL:" + today.substring(0, 7);
    }

    /** Sum of ACCRUAL days already posted this leave-year cycle. */
    BigDecimal alreadyAccrued(List<LeaveLedgerEntry> prior) {
        BigDecimal alreadyAccrued = BigDecimal.ZERO;
        if (prior != null) {
            for (LeaveLedgerEntry e : prior) {
                if (e != null && "ACCRUAL".equals(e.getType()) && e.getDays() != null) {
                    alreadyAccrued = alreadyAccrued.add(e.getDays());
                }
            }
        }
        return alreadyAccrued;
    }

    /**
     * Accrual calculator input: joining/exit window from employee facts when
     * the read path supplied them; whole month otherwise.
     */
    LeaveAccrualInput accrualInput(LeaveType type, String periodStart, String periodEnd,
                                   LeaveEmployeeFacts facts, String cycleStart, BigDecimal alreadyAccrued) {
        return new LeaveAccrualInput(
                type.getAccrualModel(),
                type.getAccrualAmount(),
                periodStart,
                periodEnd,
                facts == null ? null : facts.joiningDate(),
                facts == null ? null : facts.exitDate(),
                cycleStart,
                alreadyAccrued,
                type.getAccrualCeiling());
    }

    BigDecimal entitledAfter(LeaveBalance balance, BigDecimal credit) {
        return (balance.getEntitled() == null ? BigDecimal.ZERO : balance.getEntitled()).add(credit);
    }

    /** Builds (does not persist) the ENTITLED/ACCRUAL ledger row. */
    LeaveLedgerEntry buildAccrualEntry(String tenantId, String employeeId, String leaveTypeId,
                                       int leaveYear, BigDecimal credit, BigDecimal entitledAfter,
                                       String periodKey) {
        LeaveLedgerEntry entry = new LeaveLedgerEntry();
        entry.setTenantId(tenantId);
        entry.setEmployeeId(employeeId);
        entry.setLeaveTypeId(leaveTypeId);
        entry.setYear(leaveYear);
        entry.setBucket("ENTITLED");
        entry.setDays(credit);
        entry.setType("ACCRUAL");
        entry.setBalanceAfter(entitledAfter);
        entry.setNote(periodKey);
        entry.setActorEmail("system");
        return entry;
    }

    static String balanceTypeId(LeaveBalance balance) {
        if (balance.getLeaveTypeId() != null) {
            return balance.getLeaveTypeId();
        }
        return balance.getLeaveType() == null ? null : balance.getLeaveType().getId();
    }
}
