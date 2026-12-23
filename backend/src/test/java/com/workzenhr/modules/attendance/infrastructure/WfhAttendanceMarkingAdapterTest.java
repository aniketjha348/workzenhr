package com.workzenhr.modules.attendance.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.platform.tenant.WfhAttendanceMarkingPort;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * WFH attendance marking: create-only per (tenant, employee, date), idempotent
 * on replay, and never overwrite an existing attendance fact.
 */
class WfhAttendanceMarkingAdapterTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";
    private static final Instant NOW = Instant.parse("2026-12-23T05:00:00Z");

    private AttendanceRecordRepository repository;
    private WfhAttendanceMarkingAdapter adapter;

    @BeforeEach
    void setUp() {
        repository = mock(AttendanceRecordRepository.class);
        adapter = new WfhAttendanceMarkingAdapter(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static AttendanceRecord row(String date, AttendanceStatus status) {
        AttendanceRecord record = new AttendanceRecord(TENANT, EMPLOYEE, LocalDate.parse(date));
        record.setStatus(status);
        return record;
    }

    private static WfhAttendanceMarkingPort.WfhAttendanceNotice notice(
            List<String> dates, boolean halfDay) {
        return new WfhAttendanceMarkingPort.WfhAttendanceNotice(
                TENANT, EMPLOYEE, dates, halfDay, "wfh-1");
    }

    @Test
    void createsWfhRowsOnlyForMissingDays() {
        when(repository.findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                TENANT, EMPLOYEE, LocalDate.parse("2026-12-24"), LocalDate.parse("2026-12-26")))
                .thenReturn(List.of(row("2026-12-25", AttendanceStatus.PRESENT)));

        adapter.markApprovedWfh(notice(
                List.of("2026-12-24", "2026-12-25", "2026-12-26"), false));

        ArgumentCaptor<AttendanceRecord> saved = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(repository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues())
                .extracting(AttendanceRecord::getDate)
                .containsExactly(LocalDate.parse("2026-12-24"), LocalDate.parse("2026-12-26"));
        assertThat(saved.getAllValues())
                .allSatisfy(record -> {
                    assertThat(record.getStatus()).isEqualTo(AttendanceStatus.WFH);
                    assertThat(record.getSource()).isEqualTo("WFH");
                    assertThat(record.getNote()).contains("Work from home");
                    assertThat(record.getBreakMinutes()).isZero();
                    assertThat(record.getLateMinutes()).isZero();
                    assertThat(record.getOvertimeMinutes()).isZero();
                    assertThat(record.getCreatedAt()).isEqualTo(java.time.LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
                });
    }

    @Test
    void replayingTheSameApprovalSavesNothing() {
        when(repository.findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                TENANT, EMPLOYEE, LocalDate.parse("2026-12-24"), LocalDate.parse("2026-12-24")))
                .thenReturn(List.of(row("2026-12-24", AttendanceStatus.WFH)));

        adapter.markApprovedWfh(notice(List.of("2026-12-24"), false));

        verify(repository, never()).save(any());
    }

    @Test
    void halfDayIsRecordedInTheNote() {
        when(repository.findByTenantIdAndEmployeeIdAndDateBetweenOrderByDateAsc(
                TENANT, EMPLOYEE, LocalDate.parse("2026-12-24"), LocalDate.parse("2026-12-24")))
                .thenReturn(List.of());

        adapter.markApprovedWfh(notice(List.of("2026-12-24"), true));

        ArgumentCaptor<AttendanceRecord> saved = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getNote()).contains("half day");
    }

    @Test
    void invalidNoticeIsANoOp() {
        adapter.markApprovedWfh(null);
        adapter.markApprovedWfh(new WfhAttendanceMarkingPort.WfhAttendanceNotice(
                " ", EMPLOYEE, List.of("2026-12-24"), false, "wfh-1"));
        adapter.markApprovedWfh(new WfhAttendanceMarkingPort.WfhAttendanceNotice(
                TENANT, EMPLOYEE, List.of(), false, "wfh-1"));
        adapter.markApprovedWfh(new WfhAttendanceMarkingPort.WfhAttendanceNotice(
                TENANT, EMPLOYEE, List.of("not-a-date"), false, "wfh-1"));

        verifyNoInteractions(repository);
    }
}
