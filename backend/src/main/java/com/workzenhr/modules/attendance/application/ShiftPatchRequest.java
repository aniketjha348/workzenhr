package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.ShiftType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Mirrors TS {@code ShiftPatchSchema}: every field optional (null = unchanged).
 * V13 merged-value rules live in the service: switching the auto check-out
 * mode to NONE/AT_SHIFT_END clears the stored value, a value-only patch is
 * validated against the stored mode, and core/half-day pairs are checked on
 * merged values. {@code weeklyOffDays}: null = unchanged, empty = clear
 * (inherit the tenant week again).
 */
public record ShiftPatchRequest(
        @Size(min = 1, max = 60) String name,
        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Expected HH:MM") String startTime,
        @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "Expected HH:MM") String endTime,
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
