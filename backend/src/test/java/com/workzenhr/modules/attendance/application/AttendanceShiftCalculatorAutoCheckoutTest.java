package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.Shift;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Pure auto check-out math (V13): FIXED_TIME, AFTER_DURATION, AT_SHIFT_END
 * (incl. overnight rollovers), NONE/malformed -&gt; empty, never before check-in.
 */
class AttendanceShiftCalculatorAutoCheckoutTest {

    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);

    private static Shift shift(String start, String end, AutoCheckOutMode mode, String value) {
        Shift shift = new Shift("tenant-1", "S", start, end);
        shift.setBreakMinutes(60);
        shift.setGraceMinutes(15);
        shift.setOvertimeAfterMinutes(45);
        shift.setAutoCheckOutMode(mode);
        shift.setAutoCheckOutValue(value);
        return shift;
    }

    @Test
    void fixedTimeUsesClockTimeOnShiftDate() {
        Optional<LocalDateTime> result = AttendanceShiftCalculator.computeAutoCheckOut(
                shift("09:00", "18:00", AutoCheckOutMode.FIXED_TIME, "18:30"),
                DATE, LocalDateTime.of(2026, 6, 15, 9, 10));
        assertThat(result).contains(LocalDateTime.of(2026, 6, 15, 18, 30));
    }

    @Test
    void fixedTimeOvernightRollsToNextMorning() {
        Optional<LocalDateTime> result = AttendanceShiftCalculator.computeAutoCheckOut(
                shift("22:00", "06:00", AutoCheckOutMode.FIXED_TIME, "06:30"),
                DATE, LocalDateTime.of(2026, 6, 15, 22, 5));
        assertThat(result).contains(LocalDateTime.of(2026, 6, 16, 6, 30));
    }

    @Test
    void afterDurationAddsMinutesToCheckIn() {
        Optional<LocalDateTime> result = AttendanceShiftCalculator.computeAutoCheckOut(
                shift("09:00", "18:00", AutoCheckOutMode.AFTER_DURATION, "480"),
                DATE, LocalDateTime.of(2026, 6, 15, 9, 0));
        assertThat(result).contains(LocalDateTime.of(2026, 6, 15, 17, 0));
    }

    @Test
    void atShiftEndUsesScheduledEndIncludingOvernight() {
        assertThat(AttendanceShiftCalculator.computeAutoCheckOut(
                        shift("09:00", "18:00", AutoCheckOutMode.AT_SHIFT_END, null),
                        DATE, LocalDateTime.of(2026, 6, 15, 9, 0)))
                .contains(LocalDateTime.of(2026, 6, 15, 18, 0));

        assertThat(AttendanceShiftCalculator.computeAutoCheckOut(
                        shift("22:00", "06:00", AutoCheckOutMode.AT_SHIFT_END, null),
                        DATE, LocalDateTime.of(2026, 6, 15, 22, 30)))
                .contains(LocalDateTime.of(2026, 6, 16, 6, 0));
    }

    @Test
    void noneNullAndMalformedValuesYieldEmptyAndNeverBeforeCheckIn() {
        assertThat(AttendanceShiftCalculator.computeAutoCheckOut(
                        shift("09:00", "18:00", AutoCheckOutMode.NONE, null),
                        DATE, LocalDateTime.of(2026, 6, 15, 9, 0)))
                .isEmpty();

        // Check-in after the scheduled end: AT_SHIFT_END would be before check-in.
        assertThat(AttendanceShiftCalculator.computeAutoCheckOut(
                        shift("09:00", "18:00", AutoCheckOutMode.AT_SHIFT_END, null),
                        DATE, LocalDateTime.of(2026, 6, 15, 19, 0)))
                .isEmpty();

        // Legacy/malformed stored values never guess a checkout.
        assertThat(AttendanceShiftCalculator.computeAutoCheckOut(
                        shift("09:00", "18:00", AutoCheckOutMode.FIXED_TIME, "soon"),
                        DATE, LocalDateTime.of(2026, 6, 15, 9, 0)))
                .isEmpty();
        assertThat(AttendanceShiftCalculator.computeAutoCheckOut(
                        shift("09:00", "18:00", AutoCheckOutMode.AFTER_DURATION, "99999"),
                        DATE, LocalDateTime.of(2026, 6, 15, 9, 0)))
                .isEmpty();
    }
}
