package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveLedgerEntryRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Facade for {@link LeaveAccrualService}: pure calculators live in
 * {@link LeaveAccrualCalculator} (accrued days for UPFRONT/MONTHLY/ANNIVERSARY
 * with ceiling, leave-year policy/splitting, working-day and NONE-default
 * sandwich counting), {@link LeaveCarryForwardCalculator} (carry-forward
 * chain ≤10y, expiry attribution/row building) and
 * {@link LeaveAccrualPostingSupport} (posting dedupe keys, already-accrued
 * sums, accrual-input assembly, ledger-row building). This class keeps the
 * transactions and every repository read/write, including the V16
 * eligibility gate via {@link LeaveEmployeeFactsReader}.
 *
 * <p>Deferred (cross-module, documented — do not silently "fix"): the TS job
 * enumerates all non-EXITED employees and reads the tenant leave-year policy;
 * neither is importable from {@code leave}. Interim behaviour preserved:
 * population = holders of a balance row for the current leave year + type;
 * employment window = facts joining/exit when supplied, else whole month;
 * leave-year policy = CALENDAR. UPFRONT posting is a no-op as in TS.
 */
@Service
public class LeaveAccrualServiceImpl implements LeaveAccrualService {

    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveLedgerEntryRepository leaveLedgerEntryRepository;
    /**
     * V16 optional eligibility/proration read path (SQL read-model over the
     * employee table). Null in the plain unit-test construction path: accrual
     * posting then preserves pre-V16 behaviour (whole-month window, no
     * eligibility gate).
     */
    private final LeaveEmployeeFactsReader employeeFactsReader;
    private final LeaveAccrualCalculator calculator;
    private final LeaveCarryForwardCalculator carryForwardCalculator;
    private final LeaveAccrualPostingSupport postingSupport;

    @Autowired
    public LeaveAccrualServiceImpl(LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository,
                                   LeaveEmployeeFactsReader employeeFactsReader) {
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leaveLedgerEntryRepository = leaveLedgerEntryRepository;
        this.employeeFactsReader = employeeFactsReader;
        this.calculator = new LeaveAccrualCalculator();
        this.carryForwardCalculator = new LeaveCarryForwardCalculator();
        this.postingSupport = new LeaveAccrualPostingSupport();
    }

    /** Pre-V16 construction (no employee read path): kept for existing callers/tests. */
    public LeaveAccrualServiceImpl(LeaveTypeRepository leaveTypeRepository,
                                   LeaveBalanceRepository leaveBalanceRepository,
                                   LeaveLedgerEntryRepository leaveLedgerEntryRepository) {
        this(leaveTypeRepository, leaveBalanceRepository, leaveLedgerEntryRepository, null);
    }

    // ------------------------------------------------------------------
    // Pure calculators (delegates; see helper classes)
    // ------------------------------------------------------------------

    @Override
    public BigDecimal accruedDaysForPeriod(LeaveAccrualInput input) {
        return calculator.accruedDaysForPeriod(input);
    }

    @Override
    public int leaveYearStartMonth(String leaveYearType, Integer leaveYearStartMonthParam) {
        return calculator.leaveYearStartMonth(leaveYearType, leaveYearStartMonthParam);
    }

    @Override
    public int leaveYearOf(String dateStr, String leaveYearType, Integer leaveYearStartMonthParam) {
        return calculator.leaveYearOf(dateStr, leaveYearType, leaveYearStartMonthParam);
    }

    @Override
    public LeaveYearBounds leaveYearBounds(int year, String leaveYearType, Integer leaveYearStartMonthParam) {
        return calculator.leaveYearBounds(year, leaveYearType, leaveYearStartMonthParam);
    }

    @Override
    public List<LeaveYearSegmentRange> splitDateRangeByLeaveYear(
            String startDate, String endDate, String leaveYearType, Integer leaveYearStartMonthParam) {
        return calculator.splitDateRangeByLeaveYear(startDate, endDate, leaveYearType, leaveYearStartMonthParam);
    }

    @Override
    public BigDecimal carriedForwardFromChain(
            List<CarryForwardChainRow> rows, int targetYear, Integer cap, int maxYearsBack) {
        return carryForwardCalculator.carriedForwardFromChain(rows, targetYear, cap, maxYearsBack);
    }

    @Override
    public BigDecimal carriedForwardFromChain(
            List<CarryForwardChainRow> rows, int targetYear, Integer cap, int maxYearsBack,
            Map<Integer, BigDecimal> expiredByYear) {
        return carryForwardCalculator.carriedForwardFromChain(rows, targetYear, cap, maxYearsBack, expiredByYear);
    }

    @Override
    public Map<Integer, BigDecimal> expiredCarryForwardByYear(
            String tenantId, String employeeId, String leaveTypeId, java.util.Collection<Integer> years) {
        Map<Integer, BigDecimal> out = new LinkedHashMap<>();
        if (leaveLedgerEntryRepository == null || tenantId == null || employeeId == null
                || leaveTypeId == null || years == null || years.isEmpty()) {
            return out;
        }
        for (Integer year : years) {
            if (year == null) {
                continue;
            }
            List<LeaveLedgerEntry> entries = leaveLedgerEntryRepository
                    .findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearOrderByCreatedAtAsc(
                            tenantId, employeeId, leaveTypeId, year);
            BigDecimal expired = carryForwardCalculator.sumExpiredCarryForward(entries);
            if (expired.signum() > 0) {
                out.put(year, expired);
            }
        }
        return out;
    }

    @Override
    public BigDecimal carryForwardDays(BigDecimal entitled, BigDecimal used, BigDecimal carriedForward, Integer cap) {
        return carryForwardCalculator.carryForwardDays(entitled, used, carriedForward, cap);
    }

    @Override
    public PendingRelease releasePending(BigDecimal pending, BigDecimal days) {
        return carryForwardCalculator.releasePending(pending, days);
    }

    @Override
    public PendingToUsedMove movePendingToUsed(BigDecimal pending, BigDecimal used, BigDecimal days) {
        return carryForwardCalculator.movePendingToUsed(pending, used, days);
    }

    @Override
    public int countWorkingDays(
            String startDate, String endDate, List<String> holidayDates, List<Integer> weeklyOffDays) {
        return calculator.countWorkingDays(startDate, endDate, holidayDates, weeklyOffDays);
    }

    @Override
    public BigDecimal countLeaveDays(
            String startDate, String endDate, List<String> holidayDates, List<Integer> weeklyOffDays,
            String sandwichPolicy, Integer sandwichMaxDays) {
        return calculator.countLeaveDays(startDate, endDate, holidayDates, weeklyOffDays, sandwichPolicy, sandwichMaxDays);
    }

    // ------------------------------------------------------------------
    // Accrual posting (daily-ops step 6 port, module-boundary adaptation)
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public int postLeaveAccruals(String tenantId, String today) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException("Tenant context is required to post leave accruals.");
        }
        LocalDate todayDate = parseOrNull(today);
        if (todayDate == null) {
            throw new BusinessException("A valid accrual date (YYYY-MM-DD) is required.");
        }

        // Leave-year policy: tenant lookup is cross-module; CALENDAR is the
        // TS fallback when the tenant row/config is absent (see class docs).
        String leaveYearType = "CALENDAR";
        Integer leaveYearStartMonthParam = 1;
        int leaveYear = calculator.leaveYearOf(today, leaveYearType, leaveYearStartMonthParam);
        LeaveYearBounds cycle = calculator.leaveYearBounds(leaveYear, leaveYearType, leaveYearStartMonthParam);
        String periodKey = postingSupport.periodKey(today);
        YearMonth ym = YearMonth.from(todayDate);
        String periodStart = ym.atDay(1).toString();
        String periodEnd = ym.atEndOfMonth().toString();

        List<LeaveType> types = leaveTypeRepository
                .findByTenantIdAndAccrualModelInAndDeletedAtIsNullOrderByNameAsc(
                        tenantId, List.of("MONTHLY", "ANNIVERSARY"));
        if (types == null || types.isEmpty()) {
            return 0;
        }
        List<LeaveType> eligible = postingSupport.eligibleTypes(types);
        if (eligible.isEmpty()) {
            return 0;
        }

        // Population known to this module: holders of a balance row for this
        // leave year. Key = employeeId + ":" + leaveTypeId.
        List<String> typeIds = postingSupport.typeIds(eligible);
        List<LeaveBalance> yearBalances = leaveBalanceRepository
                .findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc(tenantId, leaveYear);
        Map<String, LeaveBalance> balanceByKey = postingSupport.balanceByKey(yearBalances, typeIds);
        if (balanceByKey.isEmpty()) {
            return 0;
        }

        // V16: employee attributes via the SQL read-model (one batch fetch).
        // Absent reader/facts preserve pre-V16 behaviour: no eligibility gate
        // and a whole-month employment window.
        Map<String, LeaveEmployeeFacts> factsByEmployee = Map.of();
        if (employeeFactsReader != null) {
            Set<String> employeeIds = postingSupport.employeeIds(balanceByKey.values());
            Map<String, LeaveEmployeeFacts> fetched = employeeFactsReader.findByIds(tenantId, employeeIds);
            if (fetched != null) {
                factsByEmployee = fetched;
            }
        }
        LocalDate periodStartDate = parseOrNull(periodStart);

        int posted = 0;
        for (LeaveType type : eligible) {
            LeaveEligibilityPolicy policy = LeaveEligibilityPolicy.parseLenient(type.getEligibilityJson());
            for (LeaveBalance balance : new ArrayList<>(balanceByKey.values())) {
                if (!type.getId().equals(LeaveAccrualPostingSupport.balanceTypeId(balance))) {
                    continue;
                }
                String employeeId = balance.getEmployeeId();

                // V16 eligibility gate: ineligible employees accrue nothing
                // this period (checked before dedupe writes, so becoming
                // eligible later still posts).
                LeaveEmployeeFacts facts = factsByEmployee.get(employeeId);
                if (facts != null && !policy.isEligible(facts, periodStartDate)) {
                    continue;
                }

                // Serialize concurrent accrual passes (scheduler on two nodes, or a
                // manual trigger during the cron) on the balance row: the pass that
                // loses the lock blocks here until the winner commits, then sees the
                // stamp and the updated entitled. Without this the SELECT-then-INSERT
                // dedupe below double-credits. The row was read unlocked above, so
                // re-read it under the lock for the counters we mutate.
                LeaveBalance lockedBalance = leaveBalanceRepository
                        .findForUpdate(tenantId, employeeId, type.getId(), leaveYear)
                        .orElse(null);
                if (lockedBalance == null) {
                    continue;
                }
                balance = lockedBalance;

                // Dedupe: period stamp already posted for this employee/type.
                // Backstopped by uq_leave_ledger_period_stamp (V42) for any path
                // that reaches this insert without taking the lock.
                boolean alreadyStamped = leaveLedgerEntryRepository
                        .existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
                                tenantId, employeeId, type.getId(), "ACCRUAL", periodKey);
                if (alreadyStamped) {
                    continue;
                }

                List<LeaveLedgerEntry> prior = leaveLedgerEntryRepository
                        .findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearOrderByCreatedAtAsc(
                                tenantId, employeeId, type.getId(), leaveYear);
                BigDecimal alreadyAccrued = postingSupport.alreadyAccrued(prior);

                BigDecimal credit = calculator.accruedDaysForPeriod(postingSupport.accrualInput(
                        type, periodStart, periodEnd, facts, cycle.start(), alreadyAccrued));
                if (credit.signum() <= 0) {
                    continue;
                }

                BigDecimal entitledAfter = postingSupport.entitledAfter(balance, credit);
                balance.setEntitled(entitledAfter);
                leaveBalanceRepository.save(balance);

                LeaveLedgerEntry entry = postingSupport.buildAccrualEntry(
                        tenantId, employeeId, type.getId(), leaveYear, credit, entitledAfter, periodKey);
                leaveLedgerEntryRepository.save(entry);
                posted++;
            }
        }
        return posted;
    }

    @Override
    @Transactional
    public int expireCarryForward(String tenantId, String today) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException("Tenant context is required to expire carry-forward.");
        }
        LocalDate todayDate = parseOrNull(today);
        if (todayDate == null) {
            throw new BusinessException("A valid expiry date (YYYY-MM-DD) is required.");
        }
        // Same CALENDAR leave-year limitation as accrual posting (class docs).
        String leaveYearType = "CALENDAR";
        int leaveYear = calculator.leaveYearOf(today, leaveYearType, 1);
        LeaveYearBounds bounds = calculator.leaveYearBounds(leaveYear, leaveYearType, 1);
        LocalDate yearStart = parseOrNull(bounds.start());

        List<LeaveType> types = leaveTypeRepository
                .findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        if (types == null || types.isEmpty()) {
            return 0;
        }
        List<LeaveType> expiring = carryForwardCalculator.expiringTypes(types);
        if (expiring.isEmpty() || yearStart == null) {
            return 0;
        }
        List<LeaveBalance> yearBalances = leaveBalanceRepository
                .findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc(tenantId, leaveYear);
        if (yearBalances == null || yearBalances.isEmpty()) {
            return 0;
        }

        int written = 0;
        String note = carryForwardCalculator.expiryNote(leaveYear);
        for (LeaveBalance balance : yearBalances) {
            if (balance == null || balance.getEmployeeId() == null) {
                continue;
            }
            String typeId = LeaveAccrualPostingSupport.balanceTypeId(balance);
            LeaveType type = carryForwardCalculator.findTypeById(expiring, typeId);
            if (type == null) {
                continue;
            }
            // Carry-forward into this year stays usable for expiryMonths months
            // from the leave-year start; on/after that date it expires.
            LocalDate expiryDate = carryForwardCalculator.expiryDate(
                    yearStart, type.getCarryForwardExpiryMonths());
            if (todayDate.isBefore(expiryDate)) {
                continue;
            }
            String employeeId = balance.getEmployeeId();
            boolean alreadyExpired = leaveLedgerEntryRepository
                    .existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
                            tenantId, employeeId, type.getId(), "EXPIRED", note);
            if (alreadyExpired) {
                continue;
            }
            BigDecimal carryForwardIn = carryForwardIntoYear(tenantId, employeeId, type, leaveYear);
            // FIFO: used+pending absorb carry-forward first; the unabsorbed
            // remainder is what expires. Bucket ageing is not stored per-day;
            // FIFO is the documented attribution (see class docs).
            BigDecimal amount = carryForwardCalculator.expiryAmount(
                    carryForwardIn, balance.getUsed(), balance.getPending());
            if (amount.signum() <= 0) {
                continue;
            }
            LeaveLedgerEntry entry = carryForwardCalculator.buildExpiredEntry(
                    tenantId, employeeId, type.getId(), leaveYear, note, carryForwardIn, amount);
            leaveLedgerEntryRepository.save(entry);
            written++;
        }
        return written;
    }

    private BigDecimal carryForwardIntoYear(String tenantId, String employeeId, LeaveType type, int leaveYear) {
        Set<Integer> years = carryForwardCalculator.yearsBack(leaveYear, CARRY_FORWARD_MAX_YEARS_BACK);
        List<LeaveBalance> rows = leaveBalanceRepository
                .findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearInOrderByYearDesc(
                        tenantId, employeeId, type.getId(), years);
        List<CarryForwardChainRow> chain = carryForwardCalculator.chainRows(rows);
        Map<Integer, BigDecimal> expired = expiredCarryForwardByYear(
                tenantId, employeeId, type.getId(), years);
        // The current year's own expiry is not written yet (dedupe above), so
        // the chain result is the pre-expiry allowance this job writes off.
        return carryForwardCalculator.carriedForwardFromChain(chain, leaveYear, type.getCarryForwardCap(),
                CARRY_FORWARD_MAX_YEARS_BACK, expired);
    }

    // ------------------------------------------------------------------
    // Helpers (kept for existing same-package callers)
    // ------------------------------------------------------------------

    static LocalDate parseOrNull(String value) {
        return LeaveAccrualCalculator.parseOrNull(value);
    }

    /** TS round2: {@code Math.round((n + EPSILON) * 100) / 100}, pinned to 2dp. */
    static BigDecimal round2(double n) {
        return LeaveAccrualCalculator.round2(n);
    }
}
