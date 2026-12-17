package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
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
 * Punch rules mirrored from TS {@code punch.service.server.ts} +
 * {@code attendanceFromShift}: check-in creates today's record from the actor
 * context, double check-in while open is rejected, late minutes are minutes
 * past the shift start minus grace, worked = raw span − break, overtime =
 * raw span − scheduled length only when past the overtime-after threshold.
 */
@ExtendWith(MockitoExtension.class)
class PunchServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final String EMPLOYEE = "emp-1";
    private static final String KOLKATA = "Asia/Kolkata";

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;

    @Mock
    private ShiftRepository shiftRepository;

    private Shift dayShift;

    @BeforeEach
    void setUp() {
        dayShift = shift("09:00", "18:00", 60, 15, 45);
        lenient()
                .when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(
                        TENANT, Boolean.TRUE))
                .thenReturn(Optional.of(dayShift));
        lenient()
                .when(attendanceRecordRepository
                        .findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                                anyString(), anyString(), any()))
                .thenReturn(List.of());
        lenient().when(attendanceRecordRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private PunchServiceImpl serviceAt(String instant) {
        return new PunchServiceImpl(
                attendanceRecordRepository,
                shiftRepository,
                Clock.fixed(Instant.parse(instant), ZoneId.of("UTC")));
    }

    private PunchActorContext ctx() {
        return new PunchActorContext(TENANT, EMPLOYEE, KOLKATA);
    }

    @Test
    void checkInCreatesRecordWithActorTenantAndEmployee() {
        // 03:45Z = 09:15 IST; grace 15 → exactly at the grace boundary, not late.
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.empty());

        AttendanceRecordDTO dto = serviceAt("2026-06-15T03:45:00Z").checkIn(ctx());

        ArgumentCaptor<AttendanceRecord> captor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(attendanceRecordRepository).save(captor.capture());
        AttendanceRecord saved = captor.getValue();
        assertThat(saved.getTenantId()).isEqualTo(TENANT);
        assertThat(saved.getEmployeeId()).isEqualTo(EMPLOYEE);
        assertThat(saved.getDate()).isEqualTo(LocalDate.of(2026, 6, 15));
        assertThat(saved.getCheckIn()).isEqualTo(LocalDateTime.of(2026, 6, 15, 9, 15));
        assertThat(saved.getSource()).isEqualTo("WEB");

        assertThat(dto.employeeId()).isEqualTo(EMPLOYEE);
        assertThat(dto.date()).isEqualTo(LocalDate.of(2026, 6, 15));
        assertThat(dto.checkIn()).isEqualTo(LocalDateTime.of(2026, 6, 15, 9, 15));
        assertThat(dto.status()).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(dto.lateMinutes()).isZero();
    }

    @Test
    void checkInStoresOptionalGeoLocation() {
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.empty());
        PunchGeo geo = PunchGeo.of(18.5204, 73.8567, 12.5);

        AttendanceRecordDTO dto = serviceAt("2026-06-15T03:45:00Z").checkIn(ctx(), geo);

        ArgumentCaptor<AttendanceRecord> captor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(attendanceRecordRepository).save(captor.capture());
        AttendanceRecord saved = captor.getValue();
        assertThat(saved.getCheckInLatitude()).isEqualTo(18.5204);
        assertThat(saved.getCheckInLongitude()).isEqualTo(73.8567);
        assertThat(saved.getCheckInAccuracyMeters()).isEqualTo(12.5);
        assertThat(dto.checkInLatitude()).isEqualTo(18.5204);
        assertThat(dto.checkInLongitude()).isEqualTo(73.8567);
        assertThat(dto.checkInAccuracyMeters()).isEqualTo(12.5);
    }

    @Test
    void doubleCheckInWhileOpenIsRejected() {
        AttendanceRecord open = record("rec-1", LocalDate.of(2026, 6, 15));
        open.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 0));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.of(open));

        assertThatThrownBy(() -> serviceAt("2026-06-15T04:00:00Z").checkIn(ctx()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already checked in");
        verify(attendanceRecordRepository, never()).save(any());
    }

    @Test
    void checkInOnExistingAbsentRowClaimsItAndDerivesLate() {
        // 04:00Z = 09:30 IST → 30 min past 09:00 start, minus grace 15 → LATE 15.
        AttendanceRecord absent = record("rec-1", LocalDate.of(2026, 6, 15));
        absent.setStatus(AttendanceStatus.ABSENT);
        absent.setNote("no-show");
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.of(absent));
        when(attendanceRecordRepository.claimCheckIn(
                        eq("rec-1"), eq(TENANT), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        AttendanceRecord updated = record("rec-1", LocalDate.of(2026, 6, 15));
        updated.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 30));
        updated.setStatus(AttendanceStatus.LATE);
        updated.setLateMinutes(15);
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(updated));

        AttendanceRecordDTO dto = serviceAt("2026-06-15T04:00:00Z").checkIn(ctx());

        ArgumentCaptor<AttendanceStatus> statusCaptor = ArgumentCaptor.forClass(AttendanceStatus.class);
        ArgumentCaptor<Integer> lateCaptor = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<String> noteCaptor = ArgumentCaptor.forClass(String.class);
        verify(attendanceRecordRepository)
                .claimCheckIn(
                        eq("rec-1"),
                        eq(TENANT),
                        eq(LocalDateTime.of(2026, 6, 15, 9, 30)),
                        statusCaptor.capture(),
                        lateCaptor.capture(),
                        eq("WEB"),
                        noteCaptor.capture(),
                        any());
        assertThat(statusCaptor.getValue()).isEqualTo(AttendanceStatus.LATE);
        assertThat(lateCaptor.getValue()).isEqualTo(15);
        // TS clears the stale system note on ABSENT rows when punching in.
        assertThat(noteCaptor.getValue()).isNull();
        assertThat(dto.status()).isEqualTo(AttendanceStatus.LATE);
        assertThat(dto.lateMinutes()).isEqualTo(15);
    }

    @Test
    void checkInRejectedWhenOpenShiftOnPreviousDate() {
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.empty());
        AttendanceRecord openYesterday = record("rec-0", LocalDate.of(2026, 6, 14));
        openYesterday.setCheckIn(LocalDateTime.of(2026, 6, 14, 9, 0));
        when(attendanceRecordRepository
                        .findByTenantIdAndEmployeeIdAndDateInAndCheckInIsNotNullAndCheckOutIsNull(
                                eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(openYesterday));

        assertThatThrownBy(() -> serviceAt("2026-06-15T04:00:00Z").checkIn(ctx()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("open shift from 2026-06-14");
        verify(attendanceRecordRepository, never()).save(any());
    }

    @Test
    void checkOutDerivesWorkedAndOvertimeFromShift() {
        // Check-in 09:30 (LATE 15 stored at check-in), check-out 19:30 IST.
        // Raw span 600; worked = 600 − break 60 = 540; scheduled length 540;
        // over = 60 > overtime-after 45 → overtime 60. Status stays as check-in.
        AttendanceRecord open = record("rec-1", LocalDate.of(2026, 6, 15));
        open.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 30));
        open.setStatus(AttendanceStatus.LATE);
        open.setLateMinutes(15);
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(
                        eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(open));
        when(attendanceRecordRepository.claimCheckOut(
                        eq("rec-1"), eq(TENANT), any(), any(), any(), any()))
                .thenReturn(1);
        AttendanceRecord updated = record("rec-1", LocalDate.of(2026, 6, 15));
        updated.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 30));
        updated.setCheckOut(LocalDateTime.of(2026, 6, 15, 19, 30));
        updated.setStatus(AttendanceStatus.LATE);
        updated.setLateMinutes(15);
        updated.setWorkedMinutes(540);
        updated.setOvertimeMinutes(60);
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(updated));

        AttendanceRecordDTO dto = serviceAt("2026-06-15T14:00:00Z").checkOut(ctx());

        ArgumentCaptor<Integer> workedCaptor = ArgumentCaptor.forClass(Integer.class);
        ArgumentCaptor<Integer> overtimeCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(attendanceRecordRepository)
                .claimCheckOut(
                        eq("rec-1"),
                        eq(TENANT),
                        eq(LocalDateTime.of(2026, 6, 15, 19, 30)),
                        workedCaptor.capture(),
                        overtimeCaptor.capture(),
                        any());
        assertThat(workedCaptor.getValue()).isEqualTo(540);
        assertThat(overtimeCaptor.getValue()).isEqualTo(60);
        assertThat(dto.status()).isEqualTo(AttendanceStatus.LATE);
        assertThat(dto.workedMinutes()).isEqualTo(540);
        assertThat(dto.overtimeMinutes()).isEqualTo(60);
    }

    @Test
    void checkOutStoresOptionalGeoLocation() {
        AttendanceRecord open = record("rec-1", LocalDate.of(2026, 6, 15));
        open.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 30));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(
                        eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(open));
        when(attendanceRecordRepository.claimCheckOut(
                        eq("rec-1"), eq(TENANT), any(), any(), any(), any()))
                .thenReturn(1);
        AttendanceRecord updated = record("rec-1", LocalDate.of(2026, 6, 15));
        updated.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 30));
        updated.setCheckOut(LocalDateTime.of(2026, 6, 15, 18, 30));
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(updated));

        AttendanceRecordDTO dto = serviceAt("2026-06-15T13:00:00Z")
                .checkOut(ctx(), PunchGeo.of(19.0760, 72.8777, 8.0));

        verify(attendanceRecordRepository).save(updated);
        assertThat(updated.getCheckOutLatitude()).isEqualTo(19.0760);
        assertThat(updated.getCheckOutLongitude()).isEqualTo(72.8777);
        assertThat(updated.getCheckOutAccuracyMeters()).isEqualTo(8.0);
        assertThat(dto.checkOutLatitude()).isEqualTo(19.0760);
        assertThat(dto.checkOutLongitude()).isEqualTo(72.8777);
        assertThat(dto.checkOutAccuracyMeters()).isEqualTo(8.0);
    }

    @Test
    void checkOutWithinOvertimeThresholdYieldsZeroOvertime() {
        // Check-out 19:00 IST: raw 570, over = 30 ≤ 45 → overtime 0; worked = 510.
        AttendanceRecord open = record("rec-1", LocalDate.of(2026, 6, 15));
        open.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 30));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(
                        eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of(open));
        when(attendanceRecordRepository.claimCheckOut(
                        eq("rec-1"), eq(TENANT), any(), any(), any(), any()))
                .thenReturn(1);
        AttendanceRecord updated = record("rec-1", LocalDate.of(2026, 6, 15));
        updated.setWorkedMinutes(510);
        updated.setOvertimeMinutes(0);
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(updated));

        AttendanceRecordDTO dto = serviceAt("2026-06-15T13:30:00Z").checkOut(ctx());

        assertThat(dto.workedMinutes()).isEqualTo(510);
        assertThat(dto.overtimeMinutes()).isZero();
    }

    @Test
    void checkOutWithoutCheckInIsRejected() {
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDateInOrderByDateDesc(
                        eq(TENANT), eq(EMPLOYEE), any()))
                .thenReturn(List.of());

        assertThatThrownBy(() -> serviceAt("2026-06-15T13:30:00Z").checkOut(ctx()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("have not checked in");
    }

    @Test
    void overnightPunchAttributesToPreviousShiftDate() {
        // 22:00–06:00 shift; 19:30Z = 01:00 IST next day → belongs to 2026-06-15's shift.
        Shift nightShift = shift("22:00", "06:00", 60, 15, 45);
        when(shiftRepository.findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(TENANT, Boolean.TRUE))
                .thenReturn(Optional.of(nightShift));
        when(attendanceRecordRepository.findByTenantIdAndEmployeeIdAndDate(
                        TENANT, EMPLOYEE, LocalDate.of(2026, 6, 15)))
                .thenReturn(Optional.empty());

        AttendanceRecordDTO dto = serviceAt("2026-06-15T19:30:00Z").checkIn(ctx());

        // Scheduled start 2026-06-15T22:00; punch 2026-06-16T01:00 → 180 − grace 15 = 165 late.
        assertThat(dto.date()).isEqualTo(LocalDate.of(2026, 6, 15));
        assertThat(dto.status()).isEqualTo(AttendanceStatus.LATE);
        assertThat(dto.lateMinutes()).isEqualTo(165);
    }

    private static Shift shift(String start, String end, int breakMinutes, int grace, int overtimeAfter) {
        Shift shift = new Shift(TENANT, "Shift " + start + "-" + end, start, end);
        shift.setId("shift-1");
        shift.setBreakMinutes(breakMinutes);
        shift.setGraceMinutes(grace);
        shift.setOvertimeAfterMinutes(overtimeAfter);
        shift.setIsDefault(Boolean.TRUE);
        return shift;
    }

    private static AttendanceRecord record(String id, LocalDate date) {
        AttendanceRecord record = new AttendanceRecord(TENANT, EMPLOYEE, date);
        record.setId(id);
        return record;
    }
}
