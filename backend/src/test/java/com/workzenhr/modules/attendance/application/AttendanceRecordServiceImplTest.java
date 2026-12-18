package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

/**
 * Summary counts mirror TS {@code attendance-record.service.server.ts}:
 * per-day buckets zero-filled across the range, per-employee grouping with
 * overtime sums, status totals, the default 14-day window and the 92-day cap;
 * {@code /me} counts statuses and sums worked/overtime minutes over the month.
 */
@ExtendWith(MockitoExtension.class)
class AttendanceRecordServiceImplTest {

    private static final String TENANT = "tenant-1";

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;

    private AttendanceRecordServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AttendanceRecordServiceImpl(
                attendanceRecordRepository,
                Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), java.time.ZoneId.of("UTC")));
    }

    private static AttendanceRecord record(
            String employeeId, LocalDate date, AttendanceStatus status, Integer worked, Integer overtime) {
        AttendanceRecord record = new AttendanceRecord(TENANT, employeeId, date);
        record.setStatus(status);
        record.setWorkedMinutes(worked);
        record.setOvertimeMinutes(overtime);
        return record;
    }

    @Test
    void summaryCountsFixtureRecordsPerDayPerEmployeeAndTotals() {
        LocalDate from = LocalDate.of(2026, 6, 13);
        LocalDate to = LocalDate.of(2026, 6, 15);
        when(attendanceRecordRepository.findByTenantIdAndDateBetweenOrderByDateAsc(TENANT, from, to))
                .thenReturn(List.of(
                        record("emp-1", LocalDate.of(2026, 6, 13), AttendanceStatus.PRESENT, 480, 0),
                        record("emp-1", LocalDate.of(2026, 6, 14), AttendanceStatus.LATE, 500, 30),
                        record("emp-2", LocalDate.of(2026, 6, 14), AttendanceStatus.ABSENT, null, null),
                        record("emp-2", LocalDate.of(2026, 6, 15), AttendanceStatus.HALF_DAY, 240, 10),
                        record("emp-1", LocalDate.of(2026, 6, 15), AttendanceStatus.ON_LEAVE, null, 0),
                        record("emp-2", LocalDate.of(2026, 6, 15), AttendanceStatus.HOLIDAY, null, 0)));

        AttendanceSummaryResponse response = service.getAttendanceSummary(
                new AttendanceRecordActorContext(TENANT, "emp-1", List.of("attendance:read_all")),
                new AttendanceSummaryQuery(from, to));

        assertThat(response.from()).isEqualTo(from);
        assertThat(response.to()).isEqualTo(to);
        assertThat(response.perDay()).hasSize(3);
        assertThat(response.perDay().get(0).date()).isEqualTo(LocalDate.of(2026, 6, 13));
        assertThat(response.perDay().get(0).present()).isEqualTo(1);
        assertThat(response.perDay().get(1).late()).isEqualTo(1);
        assertThat(response.perDay().get(1).absent()).isEqualTo(1);
        assertThat(response.perDay().get(2).halfDay()).isEqualTo(1);
        assertThat(response.perDay().get(2).onLeave()).isEqualTo(1);
        assertThat(response.perDay().get(2).holiday()).isEqualTo(1);

        assertThat(response.totals().present()).isEqualTo(1);
        assertThat(response.totals().late()).isEqualTo(1);
        assertThat(response.totals().absent()).isEqualTo(1);
        assertThat(response.totals().onLeave()).isEqualTo(1);
        assertThat(response.totals().halfDay()).isEqualTo(1);
        assertThat(response.totals().holiday()).isEqualTo(1);

        assertThat(response.perEmployee()).hasSize(2);
        AttendanceEmployeeSummary emp1 = response.perEmployee().get(0);
        assertThat(emp1.employeeId()).isEqualTo("emp-1");
        assertThat(emp1.present()).isEqualTo(1);
        assertThat(emp1.late()).isEqualTo(1);
        assertThat(emp1.onLeave()).isEqualTo(1);
        assertThat(emp1.overtimeMinutes()).isEqualTo(30);
        AttendanceEmployeeSummary emp2 = response.perEmployee().get(1);
        assertThat(emp2.employeeId()).isEqualTo("emp-2");
        assertThat(emp2.absent()).isEqualTo(1);
        assertThat(emp2.halfDay()).isEqualTo(1);
        assertThat(emp2.holiday()).isEqualTo(1);
        assertThat(emp2.overtimeMinutes()).isEqualTo(10);
    }

    @Test
    void summaryWithoutReadAllIsSelfScopedAndNeverListsOtherEmployees() {
        LocalDate from = LocalDate.of(2026, 6, 13);
        LocalDate to = LocalDate.of(2026, 6, 15);
        when(attendanceRecordRepository.findByTenantIdAndDateBetweenOrderByDateAsc(TENANT, from, to))
                .thenReturn(List.of(
                        record("emp-1", LocalDate.of(2026, 6, 13), AttendanceStatus.PRESENT, 480, 0),
                        record("emp-2", LocalDate.of(2026, 6, 14), AttendanceStatus.ABSENT, null, null),
                        record("emp-2", LocalDate.of(2026, 6, 15), AttendanceStatus.HALF_DAY, 240, 10)));

        AttendanceSummaryResponse response = service.getAttendanceSummary(
                new AttendanceRecordActorContext(TENANT, "emp-1", List.of()),
                new AttendanceSummaryQuery(from, to));

        assertThat(response.perEmployee()).hasSize(1);
        assertThat(response.perEmployee().get(0).employeeId()).isEqualTo("emp-1");
        assertThat(response.totals().present()).isEqualTo(1);
        assertThat(response.totals().absent()).isZero();
        assertThat(response.totals().halfDay()).isZero();
        // Days with only other employees' records stay zero-filled, not leaked.
        assertThat(response.perDay()).hasSize(3);
        assertThat(response.perDay().get(1).absent()).isZero();
        assertThat(response.perDay().get(2).halfDay()).isZero();
    }

    @Test
    void summaryOwnerWildcardSeesWorkspaceRecords() {
        LocalDate from = LocalDate.of(2026, 6, 13);
        LocalDate to = LocalDate.of(2026, 6, 13);
        when(attendanceRecordRepository.findByTenantIdAndDateBetweenOrderByDateAsc(TENANT, from, to))
                .thenReturn(List.of(
                        record("emp-1", from, AttendanceStatus.PRESENT, 480, 0),
                        record("emp-2", from, AttendanceStatus.ABSENT, null, null)));

        AttendanceSummaryResponse response = service.getAttendanceSummary(
                new AttendanceRecordActorContext(TENANT, "emp-owner", List.of("*")),
                new AttendanceSummaryQuery(from, to));

        assertThat(response.perEmployee()).hasSize(2);
        assertThat(response.totals().present()).isEqualTo(1);
        assertThat(response.totals().absent()).isEqualTo(1);
    }

    @Test
    void summaryDefaultsToFourteenDaysEndingToday() {
        LocalDate expectedFrom = LocalDate.of(2026, 6, 2);
        LocalDate expectedTo = LocalDate.of(2026, 6, 15);
        when(attendanceRecordRepository.findByTenantIdAndDateBetweenOrderByDateAsc(
                        TENANT, expectedFrom, expectedTo))
                .thenReturn(List.of());

        AttendanceSummaryResponse response = service.getAttendanceSummary(
                new AttendanceRecordActorContext(TENANT, "emp-1", List.of()),
                new AttendanceSummaryQuery(null, null));

        assertThat(response.from()).isEqualTo(expectedFrom);
        assertThat(response.to()).isEqualTo(expectedTo);
        assertThat(response.perDay()).hasSize(14);
        assertThat(response.perDay()).allSatisfy(day -> {
            assertThat(day.present()).isZero();
            assertThat(day.late()).isZero();
            assertThat(day.absent()).isZero();
        });
        assertThat(response.totals().present()).isZero();
        assertThat(response.perEmployee()).isEmpty();
    }

    @Test
    void summaryRejectsRangeOver92DaysAndReversedRange() {
        assertThatThrownBy(() -> service.getAttendanceSummary(
                        new AttendanceRecordActorContext(TENANT, "emp-1", List.of()),
                        new AttendanceSummaryQuery(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 15))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("limited to 92 days");

        assertThatThrownBy(() -> service.getAttendanceSummary(
                        new AttendanceRecordActorContext(TENANT, "emp-1", List.of()),
                        new AttendanceSummaryQuery(LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 13))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must not be after");
    }

    @Test
    void myAttendanceCountsStatusesAndSumsMinutesForMonth() {
        LocalDate monthStart = LocalDate.of(2026, 6, 1);
        LocalDate monthEnd = LocalDate.of(2026, 6, 30);
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                        TENANT, "emp-1", monthStart, monthEnd))
                .thenReturn(List.of(
                        record("emp-1", LocalDate.of(2026, 6, 3), AttendanceStatus.PRESENT, 480, 0),
                        record("emp-1", LocalDate.of(2026, 6, 4), AttendanceStatus.LATE, 500, 60),
                        record("emp-1", LocalDate.of(2026, 6, 5), AttendanceStatus.ABSENT, null, null),
                        record("emp-1", LocalDate.of(2026, 6, 6), AttendanceStatus.HALF_DAY, 240, 0),
                        record("emp-1", LocalDate.of(2026, 6, 7), AttendanceStatus.HOLIDAY, null, 0)));

        MyAttendanceResponse response = service.getMyAttendance(
                new AttendanceRecordActorContext(TENANT, "emp-1", List.of()),
                new AttendanceMeQuery(null));

        assertThat(response.month()).isEqualTo("2026-06");
        assertThat(response.records()).hasSize(5);
        MyAttendanceSummary summary = response.summary();
        assertThat(summary.present()).isEqualTo(1);
        assertThat(summary.late()).isEqualTo(1);
        assertThat(summary.absent()).isEqualTo(1);
        assertThat(summary.onLeave()).isZero();
        assertThat(summary.halfDay()).isEqualTo(1);
        assertThat(summary.holiday()).isEqualTo(1);
        assertThat(summary.totalMinutes()).isEqualTo(480 + 500 + 240);
        assertThat(summary.overtimeMinutes()).isEqualTo(60);
    }

    @Test
    void listDefaultsPaginationAndMapsRows() {
        AttendanceRecord row = record("emp-1", LocalDate.of(2026, 6, 15), AttendanceStatus.PRESENT, 480, 0);
        row.setId("rec-1");
        when(attendanceRecordRepository.findAll(anySpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));

        AttendanceRecordListResponse response = service.listAttendanceRecords(
                new AttendanceRecordActorContext(TENANT, "emp-1", List.of("attendance:read_all")),
                new AttendanceRecordListQuery(null, null, null, null, null, null, null));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(attendanceRecordRepository).findAll(anySpecification(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(15);
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.pageSize()).isEqualTo(15);
        assertThat(response.total()).isEqualTo(1);
        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).id()).isEqualTo("rec-1");
        assertThat(response.rows().get(0).employeeId()).isEqualTo("emp-1");
    }

    @Test
    void listRejectsReversedRange() {
        assertThatThrownBy(() -> service.listAttendanceRecords(
                        new AttendanceRecordActorContext(TENANT, "emp-1", List.of()),
                        new AttendanceRecordListQuery(
                                null, LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 13), null, null, null, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must not be after");
    }

    @SuppressWarnings("unchecked")
    private static Specification<AttendanceRecord> anySpecification() {
        return any(Specification.class);
    }
}
