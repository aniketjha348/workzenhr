package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.ShiftType;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Mirrors TS {@code ShiftDTO} plus the {@code ShiftRow} superset fields
 * (tenantId/createdAt/updatedAt) and the list-only {@code assignedCount}
 * (set by listShifts; null on create/patch responses). The V13 management
 * fields are appended after {@code assignedCount} so existing positional
 * readers keep working; old clients simply ignore the new JSON fields.
 */
public record ShiftDTO(
        String id,
        String name,
        String startTime,
        String endTime,
        Integer breakMinutes,
        Integer graceMinutes,
        Integer overtimeAfterMinutes,
        Boolean isDefault,
        String tenantId,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Integer assignedCount,
        ShiftType shiftType,
        String coreStartTime,
        String coreEndTime,
        AutoCheckOutMode autoCheckOutMode,
        String autoCheckOutValue,
        Integer expectedHoursMinutes,
        Integer halfDayThresholdMinutes,
        List<Integer> weeklyOffDays) {
}
