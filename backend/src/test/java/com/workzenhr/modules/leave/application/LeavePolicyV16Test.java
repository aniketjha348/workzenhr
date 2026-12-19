package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveBlackout;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveRequestSegment;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveBlackoutRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveLedgerEntryRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestSegmentRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * V16 leave policy layer: eligibility (parse/ accrual / request / balance
 * visibility), half-day, sandwich counting, encashment preview,
 * carry-forward expiry, blackout rejection, negative-balance gate.
 */
class LeavePolicyV16Test {

    private LeaveRequestRepository requestRepository;
    private LeaveTypeRepository typeRepository;
    private LeaveBalanceRepository balanceRepository;
    private LeaveRequestSegmentRepository segmentRepository;
    private LeaveLedgerEntryRepository ledgerRepository;
    private LeaveBlackoutRepository blackoutRepository;
    private LeaveEmployeeFactsReader factsReader;
    private LeaveHolidayDatesReader holidayReader;
    private LeaveAccrualServiceImpl accrual;
    private LeaveRequestServiceImpl requestService;

    @BeforeEach
    void setUp() {
        requestRepository = mock(LeaveRequestRepository.class);
        when(requestRepository.claimDecision(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(1);
        typeRepository = mock(LeaveTypeRepository.class);
        balanceRepository = mock(LeaveBalanceRepository.class);
        segmentRepository = mock(LeaveRequestSegmentRepository.class);
        ledgerRepository = mock(LeaveLedgerEntryRepository.class);
        blackoutRepository = mock(LeaveBlackoutRepository.class);
        factsReader = mock(LeaveEmployeeFactsReader.class);
        holidayReader = mock(LeaveHolidayDatesReader.class);
        accrual = new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository, factsReader);
        requestService = new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository, accrual,
                (ObjectProvider<com.workzenhr.platform.tenant.LeaveDecisionNotificationPort>) null,
                null, null, blackoutRepository, factsReader, holidayReader, null, null);
        when(requestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(balanceRepository.save(any(LeaveBalance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerRepository.save(any(LeaveLedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));
        when(factsReader.findByIds(eq("tenant-1"), any())).thenReturn(Map.of());
        when(holidayReader.holidayDates(any(), any(), any())).thenReturn(List.of());
    }

    private static LeaveActorContext employeeCtx() {
        return new LeaveActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of("leave:request"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private static LeaveActorContext approverCtx() {
        return new LeaveActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr", "emp-hr",
                List.of("leave:approve", "leave:read_all"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private static LeaveActorContext selfCtx() {
        return new LeaveActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of(), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private LeaveType paidType(int quota) {
        LeaveType t = new LeaveType();
        t.setId("type-1");
        t.setTenantId("tenant-1");
        t.setName("Casual");
        t.setColorKey("emerald");
        t.setAnnualQuota(quota);
        t.setIsPaid(true);
        t.setRequiresApproval(true);
        t.setCarryForward(false);
        t.setAccrualModel("UPFRONT");
        t.setAccrualAmount(BigDecimal.ZERO);
        return t;
    }

    private LeaveBalance balance(LeaveType type, String entitled, String used, String pending) {
        LeaveBalance b = new LeaveBalance();
        b.setTenantId("tenant-1");
        b.setEmployeeId("emp-1");
        b.setLeaveType(type);
        b.setYear(2026);
        b.setEntitled(new BigDecimal(entitled));
        b.setUsed(new BigDecimal(used));
        b.setPending(new BigDecimal(pending));
        b.setCarriedForward(BigDecimal.ZERO);
        return b;
    }

    private static LeaveEmployeeFacts facts(String dept, String type, String joining, String status,
                                            Integer probationMonths, java.time.Instant confirmedAt) {
        return new LeaveEmployeeFacts("emp-1", dept, "des-1", "loc-1", type, joining, null, status,
                probationMonths, confirmedAt);
    }

    private static LocalDate nextMonday() {
        LocalDate d = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusDays(7);
        while (d.getDayOfWeek().getValue() != 1) {
            d = d.plusDays(1);
        }
        return d;
    }

    private LocalDate[] nextMonToFri() {
        LocalDate mon = nextMonday();
        return new LocalDate[]{mon, mon.plusDays(4)};
    }

    // ------------------------------------------------------------------
    // Eligibility: parse/validate + evaluator matrix
    // ------------------------------------------------------------------

    @Test
    void eligibilityParseRejectsInvalidPoliciesWith400() {
        String[] invalid = {
                "{not json",
                "{\"unknownField\":1}",
                "{\"departmentIds\":\"d1\"}",
                "{\"departmentIds\":[\"\"]}",
                "{\"minTenureMonths\":-1}",
                "{\"minTenureMonths\":1.5}",
                "{\"probationEligible\":\"no\"}",
                "{\"effectiveFrom\":\"2026-02-30\"}",
                "[\"d1\"]"
        };
        for (String json : invalid) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> LeaveEligibilityPolicy.parse(json), json);
            assertEquals(400, ex.status(), json);
        }
    }

    @Test
    void eligibilityCanonicalisesAndTreatsEmptyAsUnrestricted() {
        LeaveEligibilityPolicy policy = LeaveEligibilityPolicy.parse(
                "{\"departmentIds\":[\"d1\",\"d1\"],\"minTenureMonths\":6}");
        String canonical = policy.toCanonicalJson();
        assertTrue(canonical.contains("\"d1\""));
        assertEquals(canonical.indexOf("\"d1\""), canonical.lastIndexOf("\"d1\""), "ids deduped");
        assertTrue(canonical.contains("\"minTenureMonths\":6"));
        assertEquals(null, LeaveEligibilityPolicy.parse(" {} ").toCanonicalJson());
        assertEquals(null, LeaveEligibilityPolicy.parse(null).toCanonicalJson());
        assertTrue(LeaveEligibilityPolicy.parseLenient("{corrupt").isUnrestricted());
    }

    @Test
    void eligibilityEvaluatorMatrix() {
        LocalDate asOf = LocalDate.of(2026, 1, 1);
        LeaveEmployeeFacts emp = facts("dept-1", "full_time", "2024-01-01", "ACTIVE", null, null);

        LeaveEligibilityPolicy dept = LeaveEligibilityPolicy.parse("{\"departmentIds\":[\"dept-1\"]}");
        assertTrue(dept.isEligible(emp, asOf));
        assertFalse(dept.isEligible(facts("dept-2", "FULL_TIME", "2024-01-01", "ACTIVE", null, null), asOf));

        // employmentTypes match case-insensitively
        LeaveEligibilityPolicy types = LeaveEligibilityPolicy.parse("{\"employmentTypes\":[\"FULL_TIME\"]}");
        assertTrue(types.isEligible(emp, asOf));

        // tenure: joined 2025-06-01 -> 7 complete months at 2026-01-01 < 12
        LeaveEligibilityPolicy tenure = LeaveEligibilityPolicy.parse("{\"minTenureMonths\":12}");
        assertTrue(tenure.isEligible(emp, asOf));
        assertFalse(tenure.isEligible(facts("dept-1", "FULL_TIME", "2025-06-01", "ACTIVE", null, null), asOf));
        assertFalse(tenure.isEligible(facts("dept-1", "FULL_TIME", null, "ACTIVE", null, null), asOf));

        // probation: explicit status blocks only when probationEligible is false
        LeaveEmployeeFacts probationer = facts("dept-1", "FULL_TIME", "2025-10-01", "PROBATION", 6, null);
        assertFalse(LeaveEligibilityPolicy.parse("{\"probationEligible\":false}").isEligible(probationer, asOf));
        assertTrue(LeaveEligibilityPolicy.parse("{\"probationEligible\":true}").isEligible(probationer, asOf));
        assertTrue(LeaveEligibilityPolicy.parse("{\"departmentIds\":[\"dept-1\"]}").isEligible(probationer, asOf));

        // derived probation: ACTIVE but unconfirmed inside the window
        LeaveEmployeeFacts derived = facts("dept-1", "FULL_TIME", "2025-12-01", "ACTIVE", 6, null);
        assertFalse(LeaveEligibilityPolicy.parse("{\"probationEligible\":false}").isEligible(derived, asOf));

        // effectiveFrom in the future: policy not yet in force
        assertTrue(LeaveEligibilityPolicy.parse(
                "{\"departmentIds\":[\"dept-9\"],\"effectiveFrom\":\"2026-06-01\"}").isEligible(emp, asOf));

        // unknown facts stay eligible (pre-V16 paths without a read model)
        assertTrue(dept.isEligible(null, asOf));
    }

    @Test
    void leaveTypeCreateValidatesEligibilityAndStoresCanonical() {
        LeaveTypeServiceImpl service = new LeaveTypeServiceImpl(typeRepository, requestRepository);
        when(typeRepository.findByTenantIdAndName("tenant-1", "Casual")).thenReturn(Optional.empty());
        when(typeRepository.save(any(LeaveType.class))).thenAnswer(inv -> inv.getArgument(0));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.createLeaveType(employeeCtx(),
                new CreateLeaveTypeRequest("Casual", null, null, null, null, null, null, null, null, null, null, null,
                        "{\"bogus\":1}", null, null, null, null, null, null, null, null, null)));
        assertEquals(400, ex.status());
        verify(typeRepository, never()).save(any());

        service.createLeaveType(employeeCtx(),
                new CreateLeaveTypeRequest("Casual", null, null, null, null, null, null, null, null, null, null, null,
                        "{\"departmentIds\":[\"d1\"],\"minTenureMonths\":6}", "INCLUDE_BOTH", 2,
                        true, new BigDecimal("5"), new BigDecimal("10"), 3, true, false, 5));
        ArgumentCaptor<LeaveType> captor = ArgumentCaptor.forClass(LeaveType.class);
        verify(typeRepository).save(captor.capture());
        LeaveType saved = captor.getValue();
        assertTrue(saved.getEligibilityJson().contains("\"d1\""));
        assertEquals("INCLUDE_BOTH", saved.getSandwichPolicy());
        assertEquals(2, saved.getSandwichMaxDays());
        assertEquals(3, saved.getCarryForwardExpiryMonths());
        assertEquals(Boolean.TRUE, saved.getAllowNegativeBalance());
    }

    // ------------------------------------------------------------------
    // Eligibility enforcement: accrual skip + request reject + visibility
    // ------------------------------------------------------------------

    private LeaveType monthlyTypeWithEligibility(String eligibilityJson) {
        LeaveType t = paidType(12);
        t.setAccrualModel("MONTHLY");
        t.setAccrualAmount(new BigDecimal("2"));
        t.setEligibilityJson(eligibilityJson);
        return t;
    }

    private void stubAccrualPopulation(LeaveType type, LeaveBalance balance) {
        when(typeRepository.findByTenantIdAndAccrualModelInAndDeletedAtIsNullOrderByNameAsc(
                eq("tenant-1"), any())).thenReturn(List.of(type));
        when(balanceRepository.findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc("tenant-1", 2026))
                .thenReturn(List.of(balance));
        when(ledgerRepository.existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
                "tenant-1", "emp-1", "type-1", "ACCRUAL", "ACCRUAL:2026-03")).thenReturn(false);
        when(ledgerRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearOrderByCreatedAtAsc(
                "tenant-1", "emp-1", "type-1", 2026)).thenReturn(List.of());
        // Accrual re-reads the row under PESSIMISTIC_WRITE (audit fix) before stamping.
        when(balanceRepository.findForUpdate("tenant-1", "emp-1", "type-1", 2026))
                .thenReturn(Optional.of(balance));
    }

    @Test
    void accrualSkipsIneligibleEmployee() {
        LeaveType type = monthlyTypeWithEligibility("{\"departmentIds\":[\"dept-allowed\"]}");
        LeaveBalance balance = balance(type, "12", "0", "0");
        stubAccrualPopulation(type, balance);
        when(factsReader.findByIds(eq("tenant-1"), any()))
                .thenReturn(Map.of("emp-1", facts("dept-other", "FULL_TIME", "2024-01-01", "ACTIVE", null, null)));

        assertEquals(0, accrual.postLeaveAccruals("tenant-1", "2026-03-15"));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));
        assertEquals(0, new BigDecimal("12").compareTo(balance.getEntitled()));
    }

    @Test
    void accrualPostsForEligibleEmployeeUsingFactsWindow() {
        LeaveType type = monthlyTypeWithEligibility("{\"departmentIds\":[\"dept-allowed\"]}");
        LeaveBalance balance = balance(type, "12", "0", "0");
        stubAccrualPopulation(type, balance);
        when(factsReader.findByIds(eq("tenant-1"), any()))
                .thenReturn(Map.of("emp-1", facts("dept-allowed", "FULL_TIME", "2024-01-01", "ACTIVE", null, null)));

        assertEquals(1, accrual.postLeaveAccruals("tenant-1", "2026-03-15"));
        assertEquals(0, new BigDecimal("14.00").compareTo(balance.getEntitled()));
    }

    @Test
    void requestCreateRejectsIneligibleEmployee() {
        LeaveType type = paidType(12);
        type.setEligibilityJson("{\"departmentIds\":[\"dept-allowed\"]}");
        LocalDate[] range = nextMonToFri();
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(factsReader.findByIds(eq("tenant-1"), any()))
                .thenReturn(Map.of("emp-1", facts("dept-other", "FULL_TIME", "2024-01-01", "ACTIVE", null, null)));

        BusinessException ex = assertThrows(BusinessException.class, () -> requestService.createLeaveRequest(
                employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), "Family trip")));
        assertTrue(ex.getMessage().contains("not eligible"), ex.getMessage());
        verify(requestRepository, never()).save(any(LeaveRequest.class));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));
    }

    @Test
    void balanceListingExcludesIneligibleAndKeepsUnknown() {
        LeaveType type = paidType(12);
        type.setEligibilityJson("{\"departmentIds\":[\"dept-allowed\"]}");
        LeaveBalance balance = balance(type, "10", "0", "0");
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1")).thenReturn(List.of(balance));
        LeaveBalanceServiceImpl service = new LeaveBalanceServiceImpl(balanceRepository, accrual, factsReader);

        when(factsReader.findByIds(eq("tenant-1"), any()))
                .thenReturn(Map.of("emp-1", facts("dept-other", "FULL_TIME", "2024-01-01", "ACTIVE", null, null)));
        assertEquals(0, service.getLeaveBalances(selfCtx(), new LeaveBalanceQuery(2026, null)).rows().size());

        // Unknown facts (read path has no row): pre-V16 visibility preserved.
        when(factsReader.findByIds(eq("tenant-1"), any())).thenReturn(Map.of());
        assertEquals(1, service.getLeaveBalances(selfCtx(), new LeaveBalanceQuery(2026, null)).rows().size());
    }

    // ------------------------------------------------------------------
    // Half-day
    // ------------------------------------------------------------------

    @Test
    void halfDayCreateReservesHalfAndLedgerDebitsHalf() {
        LeaveType type = paidType(12);
        LeaveBalance balance = balance(type, "12", "0", "0");
        LocalDate monday = nextMonday();
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(requestRepository.findOverlappingRequest(any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(balanceRepository.findForUpdate(
                eq("tenant-1"), eq("emp-1"), eq("type-1"), any())).thenReturn(Optional.of(balance));

        CreateLeaveRequestResponse response = requestService.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", monday.toString(), monday.toString(),
                        "Half day errand", true));

        assertEquals(0, new BigDecimal("0.5").compareTo(response.request().days()));
        assertEquals(Boolean.TRUE, response.request().halfDay());
        assertEquals(0, new BigDecimal("0.5").compareTo(balance.getPending()));
        ArgumentCaptor<LeaveLedgerEntry> captor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        assertEquals("REQUESTED", captor.getValue().getType());
        assertEquals(0, new BigDecimal("0.5").compareTo(captor.getValue().getDays()));
    }

    @Test
    void halfDayApproveMovesHalfPendingToUsed() {
        LeaveType type = paidType(12);
        LocalDate monday = nextMonday();
        LeaveRequest request = new LeaveRequest();
        request.setId("req-half");
        request.setTenantId("tenant-1");
        request.setEmployeeId("emp-1");
        request.setLeaveType(type);
        request.setStartDate(monday.toString());
        request.setEndDate(monday.toString());
        request.setDays(new BigDecimal("0.5"));
        request.setHalfDay(true);
        request.setReason("Half day errand");
        request.setStatus("PENDING");
        LeaveRequestSegment segment = new LeaveRequestSegment();
        segment.setTenantId("tenant-1");
        segment.setLeaveRequest(request);
        segment.setYear(monday.getYear());
        segment.setDays(new BigDecimal("0.5"));
        segment.setStartDate(monday.toString());
        segment.setEndDate(monday.toString());
        LeaveBalance balance = balance(type, "12", "0", "0.5");
        balance.setYear(monday.getYear());
        when(requestRepository.findByIdAndTenantId("req-half", "tenant-1")).thenReturn(Optional.of(request));
        when(segmentRepository.findByLeaveRequestIdOrderByYearAsc("req-half")).thenReturn(List.of(segment));
        when(balanceRepository.findForUpdate(
                "tenant-1", "emp-1", "type-1", monday.getYear())).thenReturn(Optional.of(balance));

        requestService.decideLeaveRequest(approverCtx(), "req-half", new LeaveRequestActionRequest("approve", null));

        assertEquals(0, new BigDecimal("0.5").compareTo(balance.getUsed()));
        assertEquals(0, BigDecimal.ZERO.compareTo(balance.getPending()));
    }

    @Test
    void halfDayMultiDayRangeRejected() {
        LeaveType type = paidType(12);
        LocalDate[] range = nextMonToFri();
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));

        BusinessException ex = assertThrows(BusinessException.class, () -> requestService.createLeaveRequest(
                employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(),
                        "Half day over week", true)));
        assertTrue(ex.getMessage().contains("Half-day"), ex.getMessage());
        verify(requestRepository, never()).save(any(LeaveRequest.class));
    }

    // ------------------------------------------------------------------
    // Sandwich counting matrix
    // ------------------------------------------------------------------

    @Test
    void sandwichCountingMatrix() {
        LeaveAccrualServiceImpl calc = new LeaveAccrualServiceImpl(
                typeRepository, balanceRepository, ledgerRepository);
        List<Integer> satSunOff = List.of(0, 6);

        // Fri 2026-01-02 .. Mon 2026-01-05, Sat+Sun weekly offs sandwiched.
        assertEquals(0, new BigDecimal("2").compareTo(
                calc.countLeaveDays("2026-01-02", "2026-01-05", List.of(), satSunOff, "NONE", null)));
        assertEquals(0, new BigDecimal("4").compareTo(
                calc.countLeaveDays("2026-01-02", "2026-01-05", List.of(), satSunOff, "INCLUDE_WEEKENDS", null)));
        assertEquals(0, new BigDecimal("2").compareTo(
                calc.countLeaveDays("2026-01-02", "2026-01-05", List.of(), satSunOff, "INCLUDE_HOLIDAYS", null)));

        // Wed 2026-01-07 .. Fri 2026-01-09 with Thu holiday sandwiched.
        assertEquals(0, new BigDecimal("2").compareTo(
                calc.countLeaveDays("2026-01-07", "2026-01-09", List.of("2026-01-08"), List.of(0), "NONE", null)));
        assertEquals(0, new BigDecimal("3").compareTo(
                calc.countLeaveDays("2026-01-07", "2026-01-09", List.of("2026-01-08"), List.of(0), "INCLUDE_HOLIDAYS", null)));
        assertEquals(0, new BigDecimal("2").compareTo(
                calc.countLeaveDays("2026-01-07", "2026-01-09", List.of("2026-01-08"), List.of(0), "INCLUDE_WEEKENDS", null)));

        // Fri..Tue with Sat/Sun off + Mon holiday: INCLUDE_BOTH counts all 5.
        assertEquals(0, new BigDecimal("5").compareTo(calc.countLeaveDays(
                "2026-01-02", "2026-01-06", List.of("2026-01-05"), satSunOff, "INCLUDE_BOTH", null)));
        assertEquals(0, new BigDecimal("2").compareTo(calc.countLeaveDays(
                "2026-01-02", "2026-01-06", List.of("2026-01-05"), satSunOff, "NONE", null)));
    }

    @Test
    void sandwichThresholdAndEdgeRunsNotCounted() {
        LeaveAccrualServiceImpl calc = new LeaveAccrualServiceImpl(
                typeRepository, balanceRepository, ledgerRepository);
        List<Integer> satSunOff = List.of(0, 6);

        // Run of 2 sandwiched weekend days exceeds max 1 -> not counted.
        assertEquals(0, new BigDecimal("2").compareTo(
                calc.countLeaveDays("2026-01-02", "2026-01-05", List.of(), satSunOff, "INCLUDE_WEEKENDS", 1)));
        assertEquals(0, new BigDecimal("4").compareTo(
                calc.countLeaveDays("2026-01-02", "2026-01-05", List.of(), satSunOff, "INCLUDE_WEEKENDS", 2)));

        // Leading weekend (Sat..Sun before first working day Mon) never counts.
        assertEquals(0, new BigDecimal("1").compareTo(
                calc.countLeaveDays("2026-01-03", "2026-01-05", List.of(), satSunOff, "INCLUDE_BOTH", null)));
        // Trailing weekend after last working day (Fri) never counts.
        assertEquals(0, new BigDecimal("1").compareTo(
                calc.countLeaveDays("2026-01-02", "2026-01-04", List.of(), satSunOff, "INCLUDE_BOTH", null)));
    }

    // ------------------------------------------------------------------
    // Encashment preview + negative available
    // ------------------------------------------------------------------

    @Test
    void encashmentPreviewMathHonoursMinBalanceAndCap() {
        LeaveType type = paidType(12);
        type.setEncashmentEligible(true);
        type.setEncashmentMinBalanceDays(new BigDecimal("5"));
        type.setEncashmentMaxDays(new BigDecimal("10"));
        assertEquals(0, new BigDecimal("7").compareTo(
                LeaveBalanceServiceImpl.encashmentEligibleDays(type, new BigDecimal("12"))));

        type.setEncashmentMaxDays(new BigDecimal("3"));
        assertEquals(0, new BigDecimal("3").compareTo(
                LeaveBalanceServiceImpl.encashmentEligibleDays(type, new BigDecimal("12"))));

        type.setEncashmentMinBalanceDays(new BigDecimal("20"));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                LeaveBalanceServiceImpl.encashmentEligibleDays(type, new BigDecimal("12"))));

        type.setEncashmentEligible(false);
        type.setEncashmentMinBalanceDays(null);
        type.setEncashmentMaxDays(null);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                LeaveBalanceServiceImpl.encashmentEligibleDays(type, new BigDecimal("12"))));
    }

    @Test
    void negativeBalanceTypeReportsNegativeAvailableDefaultFloorsAtZero() {
        LeaveType negative = paidType(12);
        negative.setAllowNegativeBalance(true);
        LeaveBalance overdrawn = balance(negative, "5", "9", "0");
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1")).thenReturn(List.of(overdrawn));
        LeaveBalanceServiceImpl service = new LeaveBalanceServiceImpl(balanceRepository, accrual);
        LeaveBalanceDTO row = service.getLeaveBalances(selfCtx(), new LeaveBalanceQuery(2026, null)).rows().get(0);
        assertEquals(0, new BigDecimal("-4").compareTo(row.available()));

        LeaveType blocked = paidType(12);
        LeaveBalance alsoOverdrawn = balance(blocked, "5", "9", "0");
        when(balanceRepository.findByTenantIdAndYearAndEmployeeIdOrderByLeaveTypeIdAsc(
                "tenant-1", 2026, "emp-1")).thenReturn(List.of(alsoOverdrawn));
        LeaveBalanceDTO floored = service.getLeaveBalances(selfCtx(), new LeaveBalanceQuery(2026, null)).rows().get(0);
        assertEquals(0, BigDecimal.ZERO.compareTo(floored.available()));
    }

    // ------------------------------------------------------------------
    // Exceed-balance gate
    // ------------------------------------------------------------------

    private void stubCreateScenario(LeaveType type, LeaveBalance balance, LocalDate[] range) {
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(requestRepository.findOverlappingRequest(any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(balanceRepository.findForUpdate(
                eq("tenant-1"), eq("emp-1"), eq("type-1"), any())).thenReturn(Optional.of(balance));
    }

    @Test
    void allowNegativeBalancePermitsExceedingAllowance() {
        LeaveType type = paidType(12);
        type.setAllowNegativeBalance(true);
        LeaveBalance balance = balance(type, "2", "0", "0");
        LocalDate[] range = nextMonToFri();
        stubCreateScenario(type, balance, range);

        requestService.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), "Long trip ahead"));

        assertEquals(5, balance.getPending().intValue());
        verify(requestRepository).save(any(LeaveRequest.class));
    }

    @Test
    void defaultTypeStillBlocksExceedingAllowance() {
        LeaveType type = paidType(12);
        LeaveBalance balance = balance(type, "2", "0", "0");
        LocalDate[] range = nextMonToFri();
        stubCreateScenario(type, balance, range);

        assertThrows(BusinessException.class, () -> requestService.createLeaveRequest(
                employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), "Long trip ahead")));
        verify(requestRepository, never()).save(any(LeaveRequest.class));
    }

    // ------------------------------------------------------------------
    // Blackout
    // ------------------------------------------------------------------

    @Test
    void blackoutRejectsOverlappingRequest() {
        LeaveType type = paidType(12);
        LocalDate[] range = nextMonToFri();
        LeaveBlackout blackout = new LeaveBlackout();
        blackout.setId("bo-1");
        blackout.setTenantId("tenant-1");
        blackout.setDateFrom(range[0].toString());
        blackout.setDateTo(range[0].plusDays(2).toString());
        blackout.setReason("Inventory freeze");
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
        when(blackoutRepository.findOverlapping(eq("tenant-1"), eq("type-1"), any(), any()))
                .thenReturn(List.of(blackout));

        BusinessException ex = assertThrows(BusinessException.class, () -> requestService.createLeaveRequest(
                employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(), "Family trip")));
        assertTrue(ex.getMessage().contains("blackout"), ex.getMessage());
        assertTrue(ex.getMessage().contains("Inventory freeze"), ex.getMessage());
        verify(requestRepository, never()).save(any(LeaveRequest.class));
    }

    @Test
    void blackoutCrudValidatesRangeReasonAndType() {
        LeaveBlackoutServiceImpl service = new LeaveBlackoutServiceImpl(blackoutRepository, typeRepository);
        when(blackoutRepository.save(any(LeaveBlackout.class))).thenAnswer(inv -> inv.getArgument(0));

        // Reversed range and blank reason are rejected.
        assertThrows(BusinessException.class, () -> service.createBlackout(employeeCtx(),
                new CreateLeaveBlackoutRequest(null, "2026-01-10", "2026-01-01", "Freeze")));
        assertThrows(BusinessException.class, () -> service.createBlackout(employeeCtx(),
                new CreateLeaveBlackoutRequest(null, "2026-01-01", "2026-01-10", " ")));
        // Unknown leave type is rejected.
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("missing", "tenant-1"))
                .thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> service.createBlackout(employeeCtx(),
                new CreateLeaveBlackoutRequest("missing", "2026-01-01", "2026-01-10", "Freeze")));

        // All-types blackout (null type) is created.
        LeaveBlackoutDTO created = service.createBlackout(employeeCtx(),
                new CreateLeaveBlackoutRequest(null, "2026-01-01", "2026-01-10", "Freeze all leave"));
        assertEquals(null, created.leaveTypeId());
        assertEquals("2026-01-10", created.dateTo());
    }

    // ------------------------------------------------------------------
    // Carry-forward expiry
    // ------------------------------------------------------------------

    @Test
    void expiredCarryForwardSubtractedInChainFold() {
        LeaveAccrualServiceImpl calc = new LeaveAccrualServiceImpl(
                typeRepository, balanceRepository, ledgerRepository);
        List<CarryForwardChainRow> rows = List.of(new CarryForwardChainRow(
                2025, new BigDecimal("10"), new BigDecimal("8"), BigDecimal.ZERO));
        // CF into 2026 = 2, minus target-year expiry.
        assertEquals(0, new BigDecimal("2.00").compareTo(
                calc.carriedForwardFromChain(rows, 2026, null, 10)));
        assertEquals(0, BigDecimal.ZERO.compareTo(calc.carriedForwardFromChain(
                rows, 2026, null, 10, Map.of(2026, new BigDecimal("2")))));
        assertEquals(0, new BigDecimal("1.00").compareTo(calc.carriedForwardFromChain(
                rows, 2026, null, 10, Map.of(2026, new BigDecimal("1")))));
    }

    private LeaveType expiringType() {
        LeaveType t = paidType(12);
        t.setCarryForward(true);
        t.setCarryForwardExpiryMonths(3);
        return t;
    }

    private void stubExpiryScenario(LeaveType type, LeaveBalance current, boolean alreadyExpired) {
        LeaveBalance prior = balance(type, "10", "8", "0");
        prior.setYear(2025);
        when(typeRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("tenant-1"))
                .thenReturn(List.of(type));
        when(balanceRepository.findByTenantIdAndYearOrderByEmployeeIdAscLeaveTypeIdAsc("tenant-1", 2026))
                .thenReturn(List.of(current));
        when(balanceRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYearInOrderByYearDesc(
                eq("tenant-1"), eq("emp-1"), eq("type-1"), any(Collection.class)))
                .thenReturn(List.of(prior));
        when(ledgerRepository.existsByTenantIdAndEmployeeIdAndLeaveTypeIdAndTypeAndNote(
                "tenant-1", "emp-1", "type-1", "EXPIRED", "EXPIRED:CF:2026"))
                .thenReturn(alreadyExpired);
    }

    @Test
    void expiryJobWritesExpiredLedgerForUnabsorbedCarryForward() {
        LeaveType type = expiringType();
        LeaveBalance current = balance(type, "10", "0", "0");
        stubExpiryScenario(type, current, false);

        // Calendar year start 2026-01-01 + 3 months = 2026-04-01; May is past it.
        // CF into 2026 = 10-8 = 2, used+pending = 0 -> expires 2.
        assertEquals(1, accrual.expireCarryForward("tenant-1", "2026-05-01"));

        ArgumentCaptor<LeaveLedgerEntry> captor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        LeaveLedgerEntry entry = captor.getValue();
        assertEquals("EXPIRED", entry.getType());
        assertEquals("CARRY_FORWARD", entry.getBucket());
        assertEquals("EXPIRED:CF:2026", entry.getNote());
        assertEquals(0, new BigDecimal("-2").compareTo(entry.getDays()));
        assertEquals(0, BigDecimal.ZERO.compareTo(entry.getBalanceAfter()));
    }

    @Test
    void expiryJobSkipsBeforeExpiryDateAndWhenDeduped() {
        LeaveType type = expiringType();
        LeaveBalance current = balance(type, "10", "0", "0");
        stubExpiryScenario(type, current, false);
        assertEquals(0, accrual.expireCarryForward("tenant-1", "2026-02-01"));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));

        stubExpiryScenario(type, current, true);
        assertEquals(0, accrual.expireCarryForward("tenant-1", "2026-05-01"));
        verify(ledgerRepository, never()).save(any(LeaveLedgerEntry.class));
    }
}
