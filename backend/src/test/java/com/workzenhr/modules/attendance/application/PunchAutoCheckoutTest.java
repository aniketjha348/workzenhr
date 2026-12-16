package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Punch integration (V13): a forgotten punch-out on a previous date is
 * auto-closed at check-in time when the applicable shift's auto check-out
 * candidate is due, letting the new check-in proceed through the same atomic
 * claim. BIOMETRIC-sourced open records are never auto-closed and keep
 * blocking check-in exactly as before.
 */
@ExtendWith(MockitoExtension.class)
class PunchAutoCheckoutTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;

    @Mock
    private ShiftRepository shiftRepository;

    @Mock
    private ShiftAssignmentResolver resolver;

    private PunchServiceImpl service;
    private Shift dayShift;

    @BeforeEach
    void setUp() {
        dayShift = new Shift(TENANT, "General", "09:00", "18:00");
        dayShift.setId("shift-1");
        dayShift.setBreakMinutes(60);
        dayShift.setGraceMinutes(15);
        dayShift.setOvertimeAfterMinutes(45);
        dayShift.setAutoCheckOutMode(AutoCheckOutMode.AT_SHIFT_END);
        lenient().when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(eq(TENANT), eq(Boolean.TRUE)))
                .thenReturn(Optional.of(dayShift));
        lenient().when(resolver.resolveShift(any(), any(), any())).thenReturn(dayShift);
        lenient().when(attendanceRecordRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        // 04:00Z = 09:30 IST on 2026-06-15.
        service = new PunchServiceImpl(
                attendanceRecordRepository, shiftRepository,
                Clock.fixed(Instant.parse("2026-06-15T04:00:00Z"), ZoneId.of("UTC")), resolver);
    }

    private PunchActorContext ctx() {
        return new PunchActorContext(TENANT, EMPLOYEE, "Asia/Kolkata");
    }

    private AttendanceRecord openYesterday(String source) {
        AttendanceRecord record = new AttendanceRecord(TENANT, EMPLOYEE, LocalDate.of(2026, 6, 14));
        record.setId("rec-0");
        record.setCheckIn(LocalDateTime.of(2026, 6, 14, 9, 0));
        record.setSource(source);
        return record;
    }

    @Test
    void checkInAutoClosesForgottenWebPunchOutThenProceeds() {
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository
                        .findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                                eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(openYesterday("WEB")));
        when(attendanceRecordRepository.claimCheckOut(
                        eq("rec-0"), eq(TENANT), any(), any(), any(), any()))
                .thenReturn(1);

        AttendanceRecordDTO dto = service.checkIn(ctx());

        ArgumentCaptor<LocalDateTime> checkoutCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<Integer> workedCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(attendanceRecordRepository).claimCheckOut(
                eq("rec-0"), eq(TENANT), checkoutCaptor.capture(), workedCaptor.capture(), any(), any());
        assertThat(checkoutCaptor.getValue()).isEqualTo(LocalDateTime.of(2026, 6, 14, 18, 0));
        // 09:00-18:00 raw 540 - break 60 = 480 worked, no overtime.
        assertThat(workedCaptor.getValue()).isEqualTo(480);
        assertThat(dto.checkIn()).isEqualTo(LocalDateTime.of(2026, 6, 15, 9, 30));
    }

    @Test
    void biometricOpenRecordIsNeverAutoClosedAndStillBlocksCheckIn() {
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.empty());
        when(attendanceRecordRepository
                        .findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                                eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(openYesterday("BIOMETRIC")));

        assertThatThrownBy(() -> service.checkIn(ctx()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("open shift from 2026-06-14");
        verify(attendanceRecordRepository, never()).claimCheckOut(any(), any(), any(), any(), any(), any());
    }
}
