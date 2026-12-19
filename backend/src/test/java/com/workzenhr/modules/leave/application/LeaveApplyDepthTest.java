package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveBalance;
import com.workzenhr.modules.leave.domain.LeaveBlackout;
import com.workzenhr.modules.leave.domain.LeaveLedgerEntry;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveBalanceRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveBlackoutRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveLedgerEntryRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestSegmentRepository;
import com.workzenhr.modules.leave.infrastructure.LeaveTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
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
import static org.mockito.Mockito.when;

/**
 * V64 apply depth: the read-only eligibility preview (balance/exceed
 * behaviour, blackouts, overlap, holiday/sandwich context, document rule,
 * department staffing) and the create-side document + half-day-session gates.
 */
class LeaveApplyDepthTest {

    private LeaveRequestRepository requestRepository;
    private LeaveTypeRepository typeRepository;
    private LeaveBalanceRepository balanceRepository;
    private LeaveRequestSegmentRepository segmentRepository;
    private LeaveLedgerEntryRepository ledgerRepository;
    private LeaveBlackoutRepository blackoutRepository;
    private LeaveEmployeeFactsReader factsReader;
    private LeaveHolidayDatesReader holidayReader;
    private LeaveRequestServiceImpl service;

    @BeforeEach
    void setUp() {
        requestRepository = mock(LeaveRequestRepository.class);
        typeRepository = mock(LeaveTypeRepository.class);
        balanceRepository = mock(LeaveBalanceRepository.class);
        segmentRepository = mock(LeaveRequestSegmentRepository.class);
        ledgerRepository = mock(LeaveLedgerEntryRepository.class);
        blackoutRepository = mock(LeaveBlackoutRepository.class);
        factsReader = mock(LeaveEmployeeFactsReader.class);
        holidayReader = mock(LeaveHolidayDatesReader.class);
        LeaveAccrualServiceImpl accrual =
                new LeaveAccrualServiceImpl(typeRepository, balanceRepository, ledgerRepository, factsReader);
        service = new LeaveRequestServiceImpl(requestRepository, typeRepository, balanceRepository,
                segmentRepository, ledgerRepository, accrual, null, null, null,
                blackoutRepository, factsReader, holidayReader, null, null);
        when(requestRepository.save(any(LeaveRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(balanceRepository.save(any(LeaveBalance.class))).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerRepository.save(any(LeaveLedgerEntry.class))).thenAnswer(inv -> inv.getArgument(0));
        when(factsReader.findByIds(eq("tenant-1"), any())).thenReturn(Map.of(
                "emp-1", facts("d1"),
                "emp-2", facts("d1"),
                "emp-3", facts("d2")));
        when(holidayReader.holidayDates(any(), any(), any())).thenReturn(List.of());
    }

    private static LeaveEmployeeFacts facts(String departmentId) {
        return new LeaveEmployeeFacts("id", departmentId, null, null, "FULL_TIME",
                "2020-01-01", null, "ACTIVE", null, null);
    }

    private static LeaveActorContext employeeCtx() {
        return new LeaveActorContext("tenant-1", "emp@example.com", "EMPLOYEE", "user-1", "emp-1",
                List.of("leave:request"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private static LeaveActorContext approverCtx() {
        return new LeaveActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-hr", "emp-hr",
                List.of("leave:approve", "leave:read_all"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    private LeaveType type(int quota) {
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

    private void savedType(LeaveType type) {
        when(typeRepository.findByIdAndTenantIdAndDeletedAtIsNull("type-1", "tenant-1"))
                .thenReturn(Optional.of(type));
    }

    private LeaveBalance balance(LeaveType type, String entitled, String used, String pending, int year) {
        LeaveBalance b = new LeaveBalance();
        b.setTenantId("tenant-1");
        b.setEmployeeId("emp-1");
        b.setLeaveType(type);
        b.setYear(year);
        b.setEntitled(new BigDecimal(entitled));
        b.setUsed(new BigDecimal(used));
        b.setPending(new BigDecimal(pending));
        b.setCarriedForward(BigDecimal.ZERO);
        return b;
    }

    /** Next Mon..Fri (5 working days, Sunday-only weekly off), same-year, inside the create window. */
    private LocalDate[] monToFri() {
        LocalDate d = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusDays(7);
        while (d.getDayOfWeek().getValue() != 1) {
            d = d.plusDays(1);
        }
        if (d.getYear() != d.plusDays(4).getYear()) {
            d = d.plusDays(7);
        }
        return new LocalDate[]{d, d.plusDays(4)};
    }

    private LeavePreviewRequest preview(LeaveType type, LocalDate start, LocalDate end, Boolean halfDay,
                                        String session, String documentNote) {
        return new LeavePreviewRequest(type.getId(), start.toString(), end.toString(),
                halfDay, session, documentNote, null);
    }

    // ------------------------------------------------------------------
    // Preview
    // ------------------------------------------------------------------

    @Test
    void previewBlocksAPaidRequestBeyondTheAllowanceAndShowsTheArithmetic() {
        LeaveType type = type(10);
        savedType(type);
        LocalDate[] range = monToFri();
        int year = range[0].getYear();
        when(balanceRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYear("tenant-1", "emp-1", "type-1", year))
                .thenReturn(Optional.of(balance(type, "5", "5", "0", year)));

        LeavePreviewResponse response = service.previewLeaveRequest(employeeCtx(), "emp-1",
                preview(type, range[0], range[1], false, null, null));

        assertEquals(5, response.days().intValue());
        assertEquals("BLOCKED", response.exceedBalance());
        assertTrue(response.blockingReasons().stream().anyMatch(r -> r.contains("Not enough leave balance for " + year)),
                response.blockingReasons().toString());
        assertTrue(response.blockingReasons().stream().anyMatch(r -> r.contains("5 used")),
                response.blockingReasons().toString());
        assertEquals(0, response.segments().get(0).available().intValue());
        assertEquals(-5, response.segments().get(0).remainingAfter().intValue());
    }

    @Test
    void previewDowngradesToAWarningWhenTheTypeAllowsANegativeBalance() {
        LeaveType type = type(10);
        type.setAllowNegativeBalance(true);
        savedType(type);
        LocalDate[] range = monToFri();
        int year = range[0].getYear();
        when(balanceRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYear("tenant-1", "emp-1", "type-1", year))
                .thenReturn(Optional.of(balance(type, "1", "0", "0", year)));

        LeavePreviewResponse response = service.previewLeaveRequest(employeeCtx(), "emp-1",
                preview(type, range[0], range[1], false, null, null));

        assertEquals("NEGATIVE_ALLOWED", response.exceedBalance());
        assertTrue(response.blockingReasons().isEmpty(), response.blockingReasons().toString());
        assertTrue(response.warnings().stream().anyMatch(w -> w.contains("negative balance")));
    }

    @Test
    void previewReportsUnpaidExcessAsLopNotABlock() {
        LeaveType type = type(10);
        type.setIsPaid(false);
        savedType(type);
        LocalDate[] range = monToFri();
        int year = range[0].getYear();
        when(balanceRepository.findByTenantIdAndEmployeeIdAndLeaveTypeIdAndYear("tenant-1", "emp-1", "type-1", year))
                .thenReturn(Optional.of(balance(type, "1", "0", "0", year)));

        LeavePreviewResponse response = service.previewLeaveRequest(employeeCtx(), "emp-1",
                preview(type, range[0], range[1], false, null, null));

        assertEquals("UNPAID_LOP", response.exceedBalance());
        assertTrue(response.blockingReasons().isEmpty(), response.blockingReasons().toString());
        assertTrue(response.warnings().stream().anyMatch(w -> w.contains("loss of pay")));
    }

    @Test
    void previewSurfacesBlackoutsAndOverlapsAsBlockingReasons() {
        LeaveType type = type(10);
        savedType(type);
        LocalDate[] range = monToFri();
        LeaveBlackout blackout = new LeaveBlackout();
        blackout.setDateFrom(range[0].toString());
        blackout.setDateTo(range[1].toString());
        blackout.setReason("Inventory freeze");
        when(blackoutRepository.findOverlapping("tenant-1", "type-1", range[0].toString(), range[1].toString()))
                .thenReturn(List.of(blackout));
        LeaveRequest existing = new LeaveRequest();
        existing.setId("req-existing");
        when(requestRepository.findOverlappingRequest(eq("tenant-1"), eq("emp-1"), any(), any(), any()))
                .thenReturn(Optional.of(existing));

        LeavePreviewResponse response = service.previewLeaveRequest(employeeCtx(), "emp-1",
                preview(type, range[0], range[1], false, null, null));

        assertEquals(1, response.blackouts().size());
        assertEquals("Inventory freeze", response.blackouts().get(0).reason());
        assertTrue(response.overlapsExistingRequest());
        assertTrue(response.blockingReasons().stream().anyMatch(r -> r.contains("Inventory freeze")));
        assertTrue(response.blockingReasons().stream().anyMatch(r -> r.contains("overlapping")));
    }

    @Test
    void previewCountsWeeklyOffsAndHolidaysAndKeepsTheSandwichPolicyVisible() {
        LeaveType type = type(10);
        type.setSandwichPolicy("INCLUDE_HOLIDAYS");
        savedType(type);
        LocalDate[] range = monToFri();
        String holiday = range[0].plusDays(2).toString(); // Wednesday
        when(holidayReader.holidayDates("tenant-1", range[0].toString(), range[1].toString()))
                .thenReturn(List.of(holiday));

        LeavePreviewResponse response = service.previewLeaveRequest(employeeCtx(), "emp-1",
                preview(type, range[0], range[1], false, null, null));

        assertEquals(List.of(holiday), response.holidayDatesInRange());
        assertEquals("INCLUDE_HOLIDAYS", response.sandwichPolicy());
        // Mon-Fri with a Wednesday holiday: 4 base working days + the
        // sandwiched holiday = 5 counted days.
        assertEquals(4, response.baseWorkingDays());
        assertEquals(5, response.days().intValue());
    }

    @Test
    void previewStaffingCountsSameDepartmentColleaguesOnApprovedLeave() {
        LeaveType type = type(10);
        savedType(type);
        LocalDate[] range = monToFri();
        LeaveRequest teammate = new LeaveRequest();
        teammate.setId("req-2");
        teammate.setEmployeeId("emp-2");
        teammate.setStatus("APPROVED");
        LeaveRequest otherDept = new LeaveRequest();
        otherDept.setId("req-3");
        otherDept.setEmployeeId("emp-3");
        otherDept.setStatus("APPROVED");
        when(requestRepository.findApprovedInRange("tenant-1", "APPROVED", range[0].toString(), range[1].toString()))
                .thenReturn(List.of(teammate, otherDept));

        LeavePreviewResponse response = service.previewLeaveRequest(approverCtx(), "emp-hr",
                new LeavePreviewRequest(type.getId(), range[0].toString(), range[1].toString(),
                        null, null, null, "emp-1"));

        assertEquals(1, response.staffing().onLeaveCount());
    }

    @Test
    void previewRejectsACrossUserRequestWithoutApproveOrReadAll() {
        LeaveType type = type(10);
        savedType(type);
        LocalDate[] range = monToFri();

        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.previewLeaveRequest(employeeCtx(), "emp-1",
                        new LeavePreviewRequest(type.getId(), range[0].toString(), range[1].toString(),
                                null, null, null, "emp-9")));
        assertEquals(403, ex.status());
    }

    @Test
    void previewFlagsADocumentRequirementAndAcceptsAProvidedReference() {
        LeaveType type = type(10);
        type.setDocumentRequiredAfterDays(2);
        savedType(type);
        LocalDate[] range = monToFri();

        LeavePreviewResponse missing = service.previewLeaveRequest(employeeCtx(), "emp-1",
                preview(type, range[0], range[1], false, null, null));
        assertTrue(missing.documentRequired());
        assertFalse(missing.documentProvided());
        assertTrue(missing.blockingReasons().stream().anyMatch(r -> r.contains("supporting document")));

        LeavePreviewResponse provided = service.previewLeaveRequest(employeeCtx(), "emp-1",
                preview(type, range[0], range[1], false, null, "Medical certificate MC-42"));
        assertTrue(provided.documentProvided());
        assertFalse(provided.blockingReasons().stream().anyMatch(r -> r.contains("supporting document")));
    }

    // ------------------------------------------------------------------
    // Create gates
    // ------------------------------------------------------------------

    @Test
    void createRejectsALongRequestWithoutTheRequiredDocument() {
        LeaveType type = type(10);
        type.setDocumentRequiredAfterDays(2);
        savedType(type);
        LocalDate[] range = monToFri();

        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.createLeaveRequest(employeeCtx(), "emp-1",
                        new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(),
                                "Family trip")));
        assertTrue(ex.getMessage().contains("supporting document"), ex.getMessage());
    }

    @Test
    void createStoresTheDocumentReferenceAndHalfDaySession() {
        LeaveType type = type(10);
        type.setDocumentRequiredAfterDays(2);
        savedType(type);
        LocalDate[] range = monToFri();

        CreateLeaveRequestResponse response = service.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(),
                        "Family trip", null, null, "Medical certificate MC-42"));
        assertEquals("Medical certificate MC-42", response.request().documentNote());

        LocalDate monday = range[0];
        CreateLeaveRequestResponse half = service.createLeaveRequest(employeeCtx(), "emp-1",
                new CreateLeaveRequestRequest("type-1", monday.toString(), monday.toString(),
                        "Half day errand", true, "pm", null));
        assertEquals("PM", half.request().halfDaySession());
        assertEquals(0, new BigDecimal("0.5").compareTo(half.request().days()));
    }

    @Test
    void createRejectsASessionOnAWholeDayRequest() {
        LeaveType type = type(10);
        savedType(type);
        LocalDate[] range = monToFri();

        BusinessException ex = assertThrows(BusinessException.class, () ->
                service.createLeaveRequest(employeeCtx(), "emp-1",
                        new CreateLeaveRequestRequest("type-1", range[0].toString(), range[1].toString(),
                                "Family trip", false, "AM", null)));
        assertTrue(ex.getMessage().contains("half-day"), ex.getMessage());
    }
}
