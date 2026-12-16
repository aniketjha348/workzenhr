package com.workzenhr.modules.leave.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.leave.domain.LeaveRequest;
import com.workzenhr.modules.leave.domain.LeaveType;
import com.workzenhr.modules.leave.infrastructure.LeaveRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeaveCalendarServiceImplTest {

    private LeaveRequestRepository requestRepository;
    private LeaveCalendarServiceImpl service;

    @BeforeEach
    void setUp() {
        requestRepository = mock(LeaveRequestRepository.class);
        service = new LeaveCalendarServiceImpl(requestRepository);
    }

    private static LeaveActorContext ctx() {
        return new LeaveActorContext("tenant-1", "hr@example.com", "HR_ADMIN", "user-1", "emp-hr",
                List.of("leave:read_all"), List.of(0), "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
    }

    @Test
    void calendarDelegatesApprovedRangeQueryAndClipsToMonth() {
        LeaveType type = new LeaveType();
        type.setId("type-1");
        type.setName("Casual");
        type.setColorKey("emerald");

        LeaveRequest spanning = new LeaveRequest();
        spanning.setTenantId("tenant-1");
        spanning.setEmployeeId("emp-1");
        spanning.setLeaveType(type);
        spanning.setStartDate("2025-12-30");
        spanning.setEndDate("2026-01-02");
        spanning.setStatus("APPROVED");

        when(requestRepository.findApprovedInRange("tenant-1", "APPROVED", "2026-01-01", "2026-01-31"))
                .thenReturn(List.of(spanning));

        LeaveCalendarResponse response = service.getLeaveCalendar(ctx(), new LeaveCalendarQuery("2026-01"));

        verify(requestRepository).findApprovedInRange("tenant-1", "APPROVED", "2026-01-01", "2026-01-31");
        assertEquals("2026-01", response.month());
        assertEquals(31, response.days().size());
        // Clipped: only Jan 1 and Jan 2 carry the leave inside this month.
        assertEquals(1, response.days().get(0).leaves().size());
        assertEquals("2026-01-01", response.days().get(0).date());
        assertEquals("Casual", response.days().get(0).leaves().get(0).leaveTypeName());
        assertEquals(1, response.days().get(1).leaves().size());
        assertEquals(0, response.days().get(2).leaves().size());
        // Holidays are attendance-module data (deferred): empty lists.
        assertEquals(0, response.days().get(0).holidays().size());
    }

    @Test
    void holidaysReaderFillsPerDayHolidayNames() {
        when(requestRepository.findApprovedInRange("tenant-1", "APPROVED", "2026-01-01", "2026-01-31"))
                .thenReturn(List.of());
        service.setHolidayDatesReader(new LeaveHolidayDatesReader() {
            @Override
            public List<String> holidayDates(String tenantId, String fromDate, String toDate) {
                return List.of("2026-01-26");
            }

            @Override
            public java.util.Map<String, String> holidayNames(String tenantId, String fromDate, String toDate) {
                assertEquals("tenant-1", tenantId);
                assertEquals("2026-01-01", fromDate);
                assertEquals("2026-01-31", toDate);
                return java.util.Map.of("2026-01-26", "Republic Day");
            }
        });

        LeaveCalendarResponse response = service.getLeaveCalendar(ctx(), new LeaveCalendarQuery("2026-01"));

        assertEquals(1, response.days().get(25).holidays().size());
        assertEquals("Republic Day", response.days().get(25).holidays().get(0).name());
        assertEquals(0, response.days().get(0).holidays().size());
    }

    @Test
    void invalidMonthRejected() {
        assertThrows(BusinessException.class,
                () -> service.getLeaveCalendar(ctx(), new LeaveCalendarQuery("2026-13")));
    }

    /**
     * Audit H5: the calendar lists colleagues' approved absence dates, so a
     * plain employee (no {@code leave:read_all}) must be refused — and the
     * repository must never be queried for it.
     */
    @Test
    void plainEmployeeWithoutReadAllIsDeniedAndNeverQueriesLeave() {
        LeaveActorContext employee = new LeaveActorContext("tenant-1", "emp@example.com", "EMPLOYEE",
                "user-2", "emp-2", List.of("leave:request", "ess:access"), List.of(0),
                "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);

        BusinessException denied = assertThrows(BusinessException.class,
                () -> service.getLeaveCalendar(employee, new LeaveCalendarQuery("2026-01")));

        assertEquals(403, denied.status());
        org.mockito.Mockito.verifyNoInteractions(requestRepository);
    }

    /** OWNER holds "*" and keeps calendar access, like the other leave gates. */
    @Test
    void ownerWildcardStillReadsCalendar() {
        LeaveActorContext owner = new LeaveActorContext("tenant-1", "owner@example.com", "OWNER",
                "user-3", "emp-3", List.of("*"), List.of(0),
                "Asia/Kolkata", "CALENDAR", 1, Boolean.TRUE);
        when(requestRepository.findApprovedInRange("tenant-1", "APPROVED", "2026-01-01", "2026-01-31"))
                .thenReturn(List.of());

        LeaveCalendarResponse response = service.getLeaveCalendar(owner, new LeaveCalendarQuery("2026-01"));

        assertEquals(31, response.days().size());
    }
}
