package com.workzenhr.modules.leave.application;

import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveLedgerEntryRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaveAccrualServiceImplTest {

    private LeaveTypeRepository typeRepository;
    private LeaveBalanceRepository balanceRepository;
    private LeaveLedgerEntryRepository ledgerRepository;
    private LeaveAccrualServiceImpl service;

    @BeforeEach
    void setUp() {
        typeRepository = mock(LeaveTypeRepository.class);
        balanceRepository = mock(LeaveBalanceRepository.class);
        ledgerRepository = mock(LeaveLedgerEntryRepository.class);
        service = new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository);
    }

    // ------------------------------------------------------------------
    // Pure calculators (TS calculators/leave-accrual.ts etc.)
    // ------------------------------------------------------------------

    @Test
    void monthlyAccrualProratesByEmployedDays() {
        // Joined 2026-01-16: 16 of 31 days employed -> 2 * 16/31 = 1.03
        BigDecimal credit = service.accruedDaysForPeriod(new LeaveAccrualInput(
                "MONTHLY", new BigDecimal("2"), "2026-01-01", "2026-01-31",
                "2026-01-16", null, null, null, null));
        assertEquals(new BigDecimal("1.03"), credit);
    }

    @Test
    void ceilingCapsCreditAtCycleHeadroom() {
        // Amount 10 for the full month, ceiling 5 with 4 already posted -> 1.00
        BigDecimal credit = service.accruedDaysForPeriod(new LeaveAccrualInput(
                "MONTHLY", new BigDecimal("10"), "2026-01-01", "2026-01-31",
                null, null, "2026-01-01", new BigDecimal("4"), new BigDecimal("5")));
        assertEquals(new BigDecimal("1.00"), credit);
    }

    @Test
    void upfrontCreditsOnlyWhenAnchorInsidePeriodAndEmployment() {
        BigDecimal inside = service.accruedDaysForPeriod(new LeaveAccrualInput(
                "UPFRONT", new BigDecimal("12"), "2026-01-01", "2026-01-31",
                null, null, "2026-01-01", null, null));
        assertEquals(new BigDecimal("12.00"), inside);

        BigDecimal outside = service.accruedDaysForPeriod(new LeaveAccrualInput(
                "UPFRONT", new BigDecimal("12"), "2026-01-01", "2026-01-31",
                "2026-06-01", null, "2026-01-01", null, null));
        assertEquals(BigDecimal.ZERO.setScale(2), outside);
    }

    @Test
    void anniversaryCreditsFeb29JoinerOnFeb28InNonLeapYear() {
        BigDecimal credit = service.accruedDaysForPeriod(new LeaveAccrualInput(
                "ANNIVERSARY", new BigDecimal("5"), "2025-02-01", "2025-02-28",
                "2024-02-29", null, null, null, null));
        assertEquals(new BigDecimal("5.00"), credit);
    }

    @Test
    void guardsReturnZero() {
        assertEquals(BigDecimal.ZERO.setScale(2), service.accruedDaysForPeriod(new LeaveAccrualInput(
                "MONTHLY", BigDecimal.ZERO, "2026-01-01", "2026-01-31", null, null, null, null, null)));
        assertEquals(BigDecimal.ZERO.setScale(2), service.accruedDaysForPeriod(new LeaveAccrualInput(
                "MONTHLY", new BigDecimal("2"), "2026-01-31", "2026-01-01", null, null, null, null, null)));
        assertEquals(BigDecimal.ZERO.setScale(2), service.accruedDaysForPeriod(new LeaveAccrualInput(
                "MONTHLY", new BigDecimal("2"), "2026-02-30", "2026-03-01", null, null, null, null, null)));
    }

    @Test
    void workingDaysExcludeWeeklyOffsAndHolidays() {
        // 2026-01-05 (Mon) .. 2026-01-09 (Fri), Sunday off irrelevant, Tue holiday -> 4
        int days = service.countWorkingDays("2026-01-05", "2026-01-09", List.of("2026-01-06"), List.of(0));
        assertEquals(4, days);
        // Null weekly-offs fall back to Sunday-only.
        int sundayExcluded = service.countWorkingDays("2026-01-03", "2026-01-04", List.of(), null);
        assertEquals(1, sundayExcluded); // Sat counts, Sun (2026-01-04) does not
    }

    @Test
    void carryForwardChainFoldsContiguousYearsWithCap() {
        List<CarryForwardChainRow> rows = List.of(
                new CarryForwardChainRow(2024, new BigDecimal("10"), BigDecimal.valueOf(9), BigDecimal.ZERO),
                new CarryForwardChainRow(2025, new BigDecimal("10"), BigDecimal.ZERO, BigDecimal.ZERO));
        // CF(2025) = min(3, 10-9) = 1; CF(2026) = min(3, 10+1-0) = 3
        assertEquals(new BigDecimal("3.00"),
                service.carriedForwardFromChain(rows, 2026, 3, LeaveAccrualService.CARRY_FORWARD_MAX_YEARS_BACK));
    }

    @Test
    void pendingTransitionsClampAtZero() {
        PendingRelease release = service.releasePending(BigDecimal.valueOf(2), BigDecimal.valueOf(5));
        assertEquals(0, release.nextPending().intValue());
        assertEquals(-2, release.ledgerDelta().intValue());

        PendingToUsedMove move = service.movePendingToUsed(
                BigDecimal.valueOf(2), BigDecimal.valueOf(1), BigDecimal.valueOf(5));
        assertEquals(0, move.nextPending().intValue());
        assertEquals(6, move.nextUsed().intValue());
        assertEquals(-2, move.pendingDelta().intValue());
        assertEquals(5, move.usedDelta().intValue());
    }

    @Test
    void leaveYearSplittingHonoursFinancialYear() {
        List<LeaveYearSegmentRange> split = service.splitDateRangeByLeaveYear(
                "2026-03-30", "2026-04-02", "FINANCIAL", 1);
        assertEquals(2, split.size());
        assertEquals(2025, split.get(0).year());
        assertEquals("2026-03-31", split.get(0).endDate());
        assertEquals(2026, split.get(1).year());
        assertEquals("2026-04-01", split.get(1).startDate());
    }

    // ------------------------------------------------------------------
    // Posting (daily-ops port over employees known via balance rows)
    // ------------------------------------------------------------------

    private LeaveType monthlyType(String ceiling) {
        LeaveType t = new LeaveType();
        t.setId("type-1");
        t.setTenantId("tenant-1");
        t.setName("Earned");
        t.setAnnualQuota(12);
        t.setAccrualModel("MONTHLY");
        t.setAccrualAmount(new BigDecimal("2"));
        t.setAccrualCeiling(ceiling == null ? null : new BigDecimal(ceiling));
        return t;
    }

    private LeaveBalance balance(String employeeId, LeaveType type, String entitled) {
        LeaveBalance b = new LeaveBalance();
        b.setTenantId("tenant-1");
        b.setEmployeeId(employeeId);
        b.setLeaveType(type);
        b.setYear(2026);
        b.setEntitled(new BigDecimal(entitled));
        b.setUsed(BigDecimal.ZERO);
        b.setPending(BigDecimal.ZERO);
        b.setCarriedForward(BigDecimal.ZERO);
        return b;
    }

    private void stubPopulation(LeaveType type, LeaveBalance balance) {
        when(typeRepository.findByTenantIdAndAccrualModelInAndDeletedAtIsNullOrderByNameAsc(
                eq("tenant-1"), any())).thenReturn(List.of(type));
        when(balanceRepository.findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc("tenant-1", 2026))
                .thenReturn(List.of(balance));
        // The accrual loop re-reads the row under PESSIMISTIC_WRITE before
        // stamping (audit fix); the mock answers with the same instance it
        // was seeded with, so every path exercises the locked read.
        when(balanceRepository.findForUpdate("tenant-1", "emp-1", "type-1", 2026))
                .thenReturn(java.util.Optional.of(balance));
    }

    @Test
    void postingCreditsEntitledAndWritesAccrualLedger() {
        LeaveType type = monthlyType(null);
        LeaveBalance balance = balance("emp-1", type, "12");
        stubPopulation(type, balance);
        when(ledgerRepository.existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
                "tenant-1", "emp-1", "type-1", "ACCRUAL", "ACCRUAL:2026-03")).thenReturn(false);
        when(ledgerRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearOrderByCreatedAtAsc(
                "tenant-1", "emp-1", "type-1", 2026)).thenReturn(List.of());
        when(balanceRepository.save(any(LeaveBalance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerRepository.save(any(LeaveLedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));

        int posted = service.postLeaveAccruals("tenant-1", "2026-03-15");

        assertEquals(1, posted);
        assertEquals(new BigDecimal("14.00"), balance.getEntitled());
        ArgumentCaptor<LeaveLedgerEntry> captor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        LeaveLedgerEntry entry = captor.getValue();
        assertEquals("ACCRUAL", entry.getType());
        assertEquals("ENTITLED", entry.getBucket());
        assertEquals(new BigDecimal("2.00"), entry.getDays());
        assertEquals(new BigDecimal("14.00"), entry.getBalanceAfter());
        assertEquals("ACCRUAL:2026-03", entry.getNote());
        assertEquals("system", entry.getActorEmail());
    }

    @Test
    void postingRespectsCeilingAgainstLedgerSum() {
        LeaveType type = monthlyType("5");
        LeaveBalance balance = balance("emp-1", type, "12");
        stubPopulation(type, balance);
        when(ledgerRepository.existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
                "tenant-1", "emp-1", "type-1", "ACCRUAL", "ACCRUAL:2026-03")).thenReturn(false);
        LeaveLedgerEntry prior = new LeaveLedgerEntry();
        prior.setType("ACCRUAL");
        prior.setDays(new BigDecimal("4"));
        prior.setYear(2026);
        when(ledgerRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearOrderByCreatedAtAsc(
                "tenant-1", "emp-1", "type-1", 2026)).thenReturn(List.of(prior));
        when(balanceRepository.save(any(LeaveBalance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerRepository.save(any(LeaveLedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));

        int posted = service.postLeaveAccruals("tenant-1", "2026-03-15");

        assertEquals(1, posted);
        // Ceiling 5 - already 4 = headroom 1, so only 1.00 is credited.
        assertEquals(new BigDecimal("13.00"), balance.getEntitled());
        ArgumentCaptor<LeaveLedgerEntry> captor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        assertEquals(new BigDecimal("1.00"), captor.getValue().getDays());
    }

    @Test
    void postingSkipsWhenPeriodStampAlreadyExists() {
        LeaveType type = monthlyType(null);
        LeaveBalance balance = balance("emp-1", type, "12");
        stubPopulation(type, balance);
        when(ledgerRepository.existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
                "tenant-1", "emp-1", "type-1", "ACCRUAL", "ACCRUAL:2026-03")).thenReturn(true);

        int posted = service.postLeaveAccruals("tenant-1", "2026-03-15");

        assertEquals(0, posted);
        assertTrue(balance.getEntitled().compareTo(new BigDecimal("12")) == 0);
        verify(balanceRepository, never()).save(any());
        verify(ledgerRepository, never()).save(any());
    }
}
