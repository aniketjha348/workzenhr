package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.ShiftType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Mirrors TS {@code ShiftCreateSchema}. Defaults 60/15/45/false are applied
 * by the service when a field is null; startTime != endTime is a service
 * (merged-value) rule, as in TS. V13 fields are all optional (null keeps the
 * service defaults: FIXED / NONE / no core window / null thresholds / inherit
 * tenant weekly off days), so pre-V13 payloads still validate unchanged.
 * Mode/value pairing is a service rule (see AttendanceShiftCalculator).
 */
public record ShiftCreateRequest(
        @NotBlank @Size(max = 60) String name,
        @NotBlank @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Expected HH:MM") String startTime,
        @NotBlank @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Expected HH:MM") String endTime,
        @Min(0) @Max(600) Integer breakMinutes,
        @Min(0) @Max(240) Integer graceMinutes,
        @Min(0) @Max(600) Integer overtimeAfterMinutes,
        Boolean isDefault,
        ShiftType shiftType,
        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Expected HH:MM") String coreStartTime,
        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Expected HH:MM") String coreEndTime,
        AutoCheckOutMode autoCheckOutMode,
        @Size(max = 32) String autoCheckOutValue,
        @Min(1) @Max(1440) Integer expectedHoursMinutes,
        @Min(1) @Max(1440) Integer halfDayThresholdMinutes,
        @Size(max = 7) List<@Min(0) @Max(6) Integer> weeklyOffDays) {
}
