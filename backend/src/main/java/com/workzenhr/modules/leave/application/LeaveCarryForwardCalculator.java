package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Carry-forward chain (≤{@value LeaveAccrualService#CARRY_FORWARD_MAX_YEARS_BACK}y
 * back, contiguous) and carry-forward expiry attribution, extracted
 * mechanically from {@link LeaveAccrualServiceImpl}. Pure: the facade performs
 * all repository reads/writes; this helper only computes amounts and builds
 * (but never persists) EXPIRED ledger rows.
 */
final class LeaveCarryForwardCalculator {

    BigDecimal carriedForwardFromChain(
            List<CarryForwardChainRow> rows, int targetYear, Integer cap, int maxYearsBack) {
        return carriedForwardFromChain(rows, targetYear, cap, maxYearsBack, Map.of());
    }

    BigDecimal carriedForwardFromChain(
            List<CarryForwardChainRow> rows, int targetYear, Integer cap, int maxYearsBack,
            Map<Integer, BigDecimal> expiredByYear) {
        Map<Integer, CarryForwardChainRow> byYear = new LinkedHashMap<>();
        if (rows != null) {
            for (CarryForwardChainRow row : rows) {
                if (row != null && row.year() != null) {
                    byYear.put(row.year(), row);
                }
            }
        }
        int bound = Math.max(0, maxYearsBack);
        List<CarryForwardChainRow> chain = new ArrayList<>();
        for (int y = targetYear - 1; chain.size() < bound && byYear.containsKey(y); y--) {
            chain.add(byYear.get(y));
        }
        if (chain.isEmpty()) {
            return BigDecimal.ZERO.setScale(2);
        }
        // Fold forward from the earliest row in the contiguous chain.
        Collections.reverse(chain);
        BigDecimal carried = chain.get(0).carriedForward() == null
                ? BigDecimal.ZERO
                : chain.get(0).carriedForward();
        // V16: each year's carried-in is reduced by that year's expired
        // carry-forward before its leftover is computed.
        for (CarryForwardChainRow row : chain) {
            BigDecimal effectiveCarried = carried
                    .subtract(expiredAmount(expiredByYear, row.year()))
                    .max(BigDecimal.ZERO);
            carried = carryForwardDays(row.entitled(), row.used(), effectiveCarried, cap);
        }
        // And the target year's own expiry reduces the allowance in the target year.
        return LeaveAccrualCalculator.round2(
                carried.subtract(expiredAmount(expiredByYear, targetYear)).max(BigDecimal.ZERO).doubleValue());
    }

    private static BigDecimal expiredAmount(Map<Integer, BigDecimal> expiredByYear, Integer year) {
        if (expiredByYear == null || year == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal value = expiredByYear.get(year);
        return value == null ? BigDecimal.ZERO : value.max(BigDecimal.ZERO);
    }

    BigDecimal carryForwardDays(BigDecimal entitled, BigDecimal used, BigDecimal carriedForward, Integer cap) {
        BigDecimal entitledValue = entitled == null ? BigDecimal.ZERO : entitled;
        BigDecimal usedValue = used == null ? BigDecimal.ZERO : used;
        BigDecimal cfValue = carriedForward == null ? BigDecimal.ZERO : carriedForward;
        BigDecimal remaining = entitledValue.add(cfValue).subtract(usedValue).max(BigDecimal.ZERO);
        BigDecimal capped = cap == null ? remaining : remaining.min(BigDecimal.valueOf(cap));
        return LeaveAccrualCalculator.round2(capped.max(BigDecimal.ZERO).doubleValue());
    }

    PendingRelease releasePending(BigDecimal pending, BigDecimal days) {
        BigDecimal pendingValue = pending == null ? BigDecimal.ZERO : pending;
        BigDecimal daysValue = days == null ? BigDecimal.ZERO : days;
        BigDecimal nextPending = pendingValue.subtract(daysValue).max(BigDecimal.ZERO);
        return new PendingRelease(nextPending, nextPending.subtract(pendingValue));
    }

    PendingToUsedMove movePendingToUsed(BigDecimal pending, BigDecimal used, BigDecimal days) {
        BigDecimal pendingValue = pending == null ? BigDecimal.ZERO : pending;
        BigDecimal usedValue = used == null ? BigDecimal.ZERO : used;
        BigDecimal daysValue = days == null ? BigDecimal.ZERO : days;
        BigDecimal nextPending = pendingValue.subtract(daysValue).max(BigDecimal.ZERO);
        BigDecimal nextUsed = usedValue.add(daysValue);
        return new PendingToUsedMove(nextPending, nextUsed,
                nextPending.subtract(pendingValue), daysValue);
    }

    /** Sum of EXPIRED:CF magnitudes in one year's entries (facade fetched them). */
    BigDecimal sumExpiredCarryForward(List<LeaveLedgerEntry> entries) {
        BigDecimal expired = BigDecimal.ZERO;
        if (entries != null) {
            for (LeaveLedgerEntry entry : entries) {
                if (entry != null && "EXPIRED".equals(entry.getType())
                        && entry.getNote() != null && entry.getNote().startsWith("EXPIRED:CF:")
                        && entry.getDays() != null) {
                    expired = expired.add(entry.getDays().abs());
                }
            }
        }
        return expired;
    }

    /** Types whose carry-forward expires (facade already fetched non-deleted types). */
    List<LeaveType> expiringTypes(List<LeaveType> types) {
        List<LeaveType> expiring = new ArrayList<>();
        for (LeaveType t : types) {
            if (t != null && Boolean.TRUE.equals(t.getCarryForward())
                    && t.getCarryForwardExpiryMonths() != null && t.getCarryForwardExpiryMonths() >= 0) {
                expiring.add(t);
            }
        }
        return expiring;
    }

    LeaveType findTypeById(List<LeaveType> types, String typeId) {
        for (LeaveType candidate : types) {
            if (candidate.getId() != null && candidate.getId().equals(typeId)) {
                return candidate;
            }
        }
        return null;
    }

    LocalDate expiryDate(LocalDate yearStart, Integer expiryMonths) {
        return yearStart.plusMonths(expiryMonths);
    }

    Set<Integer> yearsBack(int leaveYear, int maxYearsBack) {
        Set<Integer> years = new HashSet<>();
        for (int back = 1; back <= maxYearsBack; back++) {
            years.add(leaveYear - back);
        }
        return years;
    }

    List<CarryForwardChainRow> chainRows(List<LeaveBalance> rows) {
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

    /**
     * FIFO attribution: used+pending absorb carry-forward first; the
     * unabsorbed remainder is what expires.
     */
    BigDecimal expiryAmount(BigDecimal carryForwardIn, BigDecimal used, BigDecimal pending) {
        BigDecimal consumed = decimal(used).add(decimal(pending));
        return LeaveAccrualCalculator.round2(
                carryForwardIn.subtract(consumed).max(BigDecimal.ZERO).doubleValue());
    }

    String expiryNote(int leaveYear) {
        return "EXPIRED:CF:" + leaveYear;
    }

    /** Builds (does not persist) the EXPIRED ledger row for {@code amount}. */
    LeaveLedgerEntry buildExpiredEntry(String tenantId, String employeeId, String leaveTypeId,
                                       int leaveYear, String note, BigDecimal carryForwardIn, BigDecimal amount) {
        LeaveLedgerEntry entry = new LeaveLedgerEntry();
        entry.setTenantId(tenantId);
        entry.setEmployeeId(employeeId);
        entry.setLeaveTypeId(leaveTypeId);
        entry.setYear(leaveYear);
        entry.setBucket("CARRY_FORWARD");
        entry.setDays(amount.negate());
        entry.setType("EXPIRED");
        entry.setBalanceAfter(LeaveAccrualCalculator.round2(carryForwardIn.subtract(amount).doubleValue()));
        entry.setNote(note);
        entry.setActorEmail("system");
        return entry;
    }

    private static BigDecimal decimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
