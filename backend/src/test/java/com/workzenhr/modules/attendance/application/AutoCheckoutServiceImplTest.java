package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.AttendanceRecordRepository;
import com.workzenhr.common.BusinessException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Auto check-out recompute guards (V13): closed day only, BIOMETRIC records
 * refused outright, NONE mode refused; success goes through the atomic
 * check-out claim with facts derived from the resolved shift.
 */
@ExtendWith(MockitoExtension.class)
class AutoCheckoutServiceImplTest {

    private static final String TENANT = "tenant-1";
    private static final LocalDate RECORD_DATE = LocalDate.of(2026, 6, 15);

    @Mock
    private AttendanceRecordRepository attendanceRecordRepository;

    @Mock
    private ShiftAssignmentResolver resolver;

    private AutoCheckoutServiceImpl service;
    private Shift shift;

    @BeforeEach
    void setUp() {
        service = new AutoCheckoutServiceImpl(
                attendanceRecordRepository, resolver,
                Clock.fixed(Instant.parse("2026-06-16T10:00:00Z"), ZoneId.of("UTC")));
        shift = new Shift(TENANT, "General", "09:00", "18:00");
        shift.setId("shift-1");
        shift.setBreakMinutes(60);
        shift.setGraceMinutes(15);
        shift.setOvertimeAfterMinutes(45);
        shift.setAutoCheckOutMode(AutoCheckOutMode.FIXED_TIME);
        shift.setAutoCheckOutValue("18:30");
        org.mockito.Mockito.lenient().when(resolver.resolveShift(any(), any(), any())).thenReturn(shift);
        // The claim mirrors the UPDATE onto the loaded row.
        org.mockito.Mockito.lenient().when(attendanceRecordRepository.claimCheckOut(
                        any(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    currentRecord.setCheckOut(inv.getArgument(2));
                    currentRecord.setWorkedMinutes(inv.getArgument(3));
                    currentRecord.setOvertimeMinutes(inv.getArgument(4));
                    return 1;
                });
    }

    private AttendanceRecord currentRecord;

    private ShiftActorContext ctx() {
        return new ShiftActorContext(TENANT, "hr@example.com", "HR");
    }

    private AttendanceRecord openRecord(String source) {
        AttendanceRecord record = new AttendanceRecord(TENANT, "emp-1", RECORD_DATE);
        record.setId("rec-1");
        record.setCheckIn(LocalDateTime.of(2026, 6, 15, 9, 10));
        record.setSource(source);
        currentRecord = record;
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(record));
        return record;
    }

    @Test
    void appliesFixedTimeAutoCheckoutThroughAtomicClaim() {
        openRecord("WEB");

        AttendanceRecordDTO dto = service.applyAutoCheckout(ctx(), "rec-1");

        ArgumentCaptor<LocalDateTime> checkoutCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<Integer> workedCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(attendanceRecordRepository).claimCheckOut(
                org.mockito.ArgumentMatchers.eq("rec-1"), org.mockito.ArgumentMatchers.eq(TENANT),
                checkoutCaptor.capture(), workedCaptor.capture(),
                org.mockito.ArgumentMatchers.any(), any());
        assertThat(checkoutCaptor.getValue()).isEqualTo(LocalDateTime.of(2026, 6, 15, 18, 30));
        // Raw span 560 - break 60 = 500 worked; over scheduled 540 is 20 <= 45 -> no overtime.
        assertThat(workedCaptor.getValue()).isEqualTo(500);
        assertThat(dto.checkOut()).isEqualTo(LocalDateTime.of(2026, 6, 15, 18, 30));
        assertThat(dto.workedMinutes()).isEqualTo(500);
    }

    @Test
    void refusesBiometricRecordsOutright() {
        openRecord("BIOMETRIC");

        assertThatThrownBy(() -> service.applyAutoCheckout(ctx(), "rec-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("biometric");
        verify(attendanceRecordRepository, never()).claimCheckOut(any(), any(), any(), any(), any(), any());
    }

    @Test
    void refusesOpenDayAndAlreadyCheckedOutRecords() {
        AttendanceRecord today = new AttendanceRecord(TENANT, "emp-1", LocalDate.of(2026, 6, 16));
        today.setId("rec-1");
        today.setCheckIn(LocalDateTime.of(2026, 6, 16, 9, 0));
        today.setSource("WEB");
        when(attendanceRecordRepository.findByIdAndTenantId("rec-1", TENANT)).thenReturn(Optional.of(today));
        assertThatThrownBy(() -> service.applyAutoCheckout(ctx(), "rec-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not closed yet");

        AttendanceRecord closed = openRecord("WEB");
        closed.setCheckOut(LocalDateTime.of(2026, 6, 15, 18, 0));
        assertThatThrownBy(() -> service.applyAutoCheckout(ctx(), "rec-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already has a check-out");
    }

    @Test
    void businessDayUsesTenantZoneNotUtc() {
        // 19:00Z on 15 Jun is already 00:30 on 16 Jun in Asia/Kolkata. With
        // the raw UTC clock the 15 Jun record would still look like "today"
        // and auto-check-out would be refused until 05:30 local time.
        AutoCheckoutServiceImpl zoned = new AutoCheckoutServiceImpl(
                attendanceRecordRepository, resolver,
                Clock.fixed(Instant.parse("2026-06-15T19:00:00Z"), ZoneId.of("UTC")));
        openRecord("WEB");

        com.workzenhr.platform.tenant.TenantContextHolder.set(
                new com.workzenhr.platform.tenant.TenantContext(
                        TENANT, "acme", "acme.example.com", ZoneId.of("Asia/Kolkata"), "ACTIVE"));
        try {
            AttendanceRecordDTO dto = zoned.applyAutoCheckout(ctx(), "rec-1");
            assertThat(dto.checkOut()).isEqualTo(LocalDateTime.of(2026, 6, 15, 18, 30));
        } finally {
            com.workzenhr.platform.tenant.TenantContextHolder.clear();
        }
    }

    @Test
    void refusesWhenShiftHasNoAutoCheckoutMode() {
        openRecord("WEB");
        shift.setAutoCheckOutMode(AutoCheckOutMode.NONE);
        shift.setAutoCheckOutValue(null);

        assertThatThrownBy(() -> service.applyAutoCheckout(ctx(), "rec-1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("no auto check-out configured");
        verify(attendanceRecordRepository, never()).claimCheckOut(any(), any(), any(), any(), any(), any());
    }
}
