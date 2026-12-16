package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.platform.tenant.LeaveAttendanceMarkingPort.LeaveAttendanceNotice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Adapter rule under test: create-only ON_LEAVE rows for the working days in
 * the approved range (Sunday excluded as the default weekly-off), tenant-scoped,
 * never overwriting an existing row, idempotent on re-delivery.
 *
 * <p>2026-01-05 is a Monday, so 2026-01-05..2026-01-11 is Mon..Sun: 6 working
 * days, Sunday 2026-01-11 skipped.
 */
class LeaveAttendanceMarkingAdapterTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";

    private AttendanceRecordRepository repository;
    private LeaveAttendanceMarkingAdapter adapter;

    @BeforeEach
    void setUp() {
        repository = mock(AttendanceRecordRepository.class);
        Clock clock = Clock.fixed(Instant.parse("2026-01-02T09:00:00Z"), ZoneId.of("UTC"));
        adapter = new LeaveAttendanceMarkingAdapter(repository, clock);
    }

    private static LeaveAttendanceNotice notice(String start, String end) {
        return new LeaveAttendanceNotice(TENANT, EMPLOYEE, start, end, "type-1");
    }

    private static AttendanceRecord existing(String employeeId, LocalDate date, AttendanceStatus status) {
        AttendanceRecord record = new AttendanceRecord(TENANT, employeeId, date);
        record.setStatus(status);
        return record;
    }

    private void stubRange(LocalDate from, LocalDate to, List<AttendanceRecord> rows) {
        when(repository.findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(TENANT, EMPLOYEE, from, to))
                .thenReturn(rows);
    }

    private List<AttendanceRecord> savedRows(int count) {
        ArgumentCaptor<AttendanceRecord> captor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(repository, times(count)).save(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void createsOnLeaveRowsForEveryWorkingDaySkippingSunday() {
        stubRange(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 11), List.of());

        adapter.markApprovedLeave(notice("2026-01-05", "2026-01-11"));

        List<AttendanceRecord> saved = savedRows(6);
        for (int i = 0; i < 6; i++) {
            AttendanceRecord row = saved.get(i);
            assertEquals(TENANT, row.getTenantId());
            assertEquals(EMPLOYEE, row.getEmployeeId());
            assertEquals(LocalDate.of(2026, 1, 5).plusDays(i), row.getDate());
            assertEquals(AttendanceStatus.ON_LEAVE, row.getStatus());
            assertEquals("LEAVE", row.getSource());
            assertNotNull(row.getNote());
            assertNull(row.getCheckIn());
            assertNull(row.getCheckOut());
        }
    }

    @Test
    void skipsDaysThatAlreadyHaveARecord() {
        LocalDate wednesday = LocalDate.of(2026, 1, 7);
        stubRange(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 9),
                List.of(existing(EMPLOYEE, wednesday, AttendanceStatus.PRESENT)));

        adapter.markApprovedLeave(notice("2026-01-05", "2026-01-09"));

        List<AttendanceRecord> saved = savedRows(4);
        for (AttendanceRecord row : saved) {
            assertEquals(AttendanceStatus.ON_LEAVE, row.getStatus());
            assertNotEquals(wednesday, row.getDate());
        }
    }

    @Test
    void isIdempotentWhenTheRangeIsAlreadyMarked() {
        stubRange(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 9), List.of(
                existing(EMPLOYEE, LocalDate.of(2026, 1, 5), AttendanceStatus.ON_LEAVE),
                existing(EMPLOYEE, LocalDate.of(2026, 1, 6), AttendanceStatus.ON_LEAVE),
                existing(EMPLOYEE, LocalDate.of(2026, 1, 7), AttendanceStatus.ON_LEAVE),
                existing(EMPLOYEE, LocalDate.of(2026, 1, 8), AttendanceStatus.ON_LEAVE),
                existing(EMPLOYEE, LocalDate.of(2026, 1, 9), AttendanceStatus.ON_LEAVE)));

        adapter.markApprovedLeave(notice("2026-01-05", "2026-01-09"));

        verify(repository, never()).save(any(AttendanceRecord.class));
    }

    @Test
    void singleWorkingDayCreatesOneRow() {
        stubRange(LocalDate.of(2026, 1, 6), LocalDate.of(2026, 1, 6), List.of());

        adapter.markApprovedLeave(notice("2026-01-06", "2026-01-06"));

        List<AttendanceRecord> saved = savedRows(1);
        assertEquals(LocalDate.of(2026, 1, 6), saved.get(0).getDate());
    }

    @Test
    void sundayOnlyRangeCreatesNothing() {
        stubRange(LocalDate.of(2026, 1, 11), LocalDate.of(2026, 1, 11), List.of());

        adapter.markApprovedLeave(notice("2026-01-11", "2026-01-11"));

        verify(repository, never()).save(any(AttendanceRecord.class));
    }

    @Test
    void queriesOnlyTheTenantAndEmployeeRange() {
        stubRange(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 5), List.of());

        adapter.markApprovedLeave(notice("2026-01-05", "2026-01-05"));

        verify(repository).findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                eq(TENANT), eq(EMPLOYEE), eq(LocalDate.of(2026, 1, 5)), eq(LocalDate.of(2026, 1, 5)));
        List<AttendanceRecord> saved = savedRows(1);
        assertEquals(TENANT, saved.get(0).getTenantId());
        assertEquals(EMPLOYEE, saved.get(0).getEmployeeId());
    }

    @Test
    void skipsNullOrIncompleteNotice() {
        adapter.markApprovedLeave(null);
        adapter.markApprovedLeave(new LeaveAttendanceNotice(TENANT, null, "2026-01-05", "2026-01-09", null));
        adapter.markApprovedLeave(new LeaveAttendanceNotice(null, EMPLOYEE, "2026-01-05", "2026-01-09", null));
        adapter.markApprovedLeave(new LeaveAttendanceNotice(TENANT, EMPLOYEE, "not-a-date", "2026-01-09", null));
        adapter.markApprovedLeave(new LeaveAttendanceNotice(TENANT, EMPLOYEE, "2026-01-09", "2026-01-05", null));

        verify(repository, never())
                .findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(any(), any(), any(), any());
        verify(repository, never()).save(any(AttendanceRecord.class));
    }
}
