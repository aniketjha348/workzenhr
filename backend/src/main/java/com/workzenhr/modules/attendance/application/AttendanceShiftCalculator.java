package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.AttendanceCorrection;
import com.workzenhr.modules.attendance.domain.AttendanceRecord;
import com.workzenhr.modules.attendance.domain.AttendanceStatus;
import com.workzenhr.modules.attendance.domain.AutoCheckOutMode;
import com.workzenhr.modules.attendance.domain.Holiday;
import com.workzenhr.modules.attendance.domain.Shift;
import com.workzenhr.modules.attendance.infrastructure.ShiftRepository;
import com.workzenhr.common.BusinessException;
import com.workzenhr.platform.tenant.TenantContext;
import com.workzenhr.platform.tenant.TenantContextHolder;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure attendance math shared by the punch and correction services — a port of
 * the TS {@code attendanceFromShift} / {@code shiftDateForPunch} /
 * {@code normalizeOvernightCheckOut} helpers in {@code @/lib/hr-logic} plus the
 * static fallback shift from TS {@code shift-resolution.server.ts}
 * (09:00–18:00, break 60, grace 15, overtime-after 45).
 *
 * <p>Rules mirrored from TS:
 * <ul>
 *   <li>Late: minutes past the scheduled start minus {@code graceMinutes};
 *       status LATE only when that remainder is &gt; 0, else PRESENT; the
 *       stored lateMinutes is 0 when not late. Punches never derive
 *       HALF_DAY/ABSENT/ON_LEAVE/HOLIDAY — TS punch math only returns
 *       PRESENT|LATE (those rows come from leave/nightly sync, not here).</li>
 *   <li>Worked minutes: raw check-in→check-out span minus the shift's
 *       breakMinutes (60 fallback), floored at 0.</li>
 *   <li>Overtime: raw span minus the scheduled shift length (overnight-aware);
 *       counted only when it exceeds {@code overtimeAfterMinutes}.</li>
 *   <li>Overnight attribution: a post-midnight punch before the shift end
 *       belongs to the previous calendar date's shift.</li>
 * </ul>
 *
 * <p>The helper {@link #resolveShift} stays the tenant-default → static-fallback
 * step; effective-dated/group resolution (EMPLOYEE assignment → default →
 * fallback) lives in {@link ShiftAssignmentResolver}. Employee name enrichment
 * for attendance DTOs happens in the service implementations through the
 * optional employees profile port, not here.
 */
public final class AttendanceShiftCalculator {

    private AttendanceShiftCalculator() {
    }

    /** Facts derived from a shift + punch pair (TS {@code attendanceFromShift} return). */
    public record Facts(AttendanceStatus status, int lateMinutes, Integer workedMinutes, int overtimeMinutes) {
    }

    /** TS {@code FALLBACK_SHIFT} (shift-resolution.server.ts), used when a tenant has no shifts at all. */
    public static Shift fallbackShift() {
        Shift shift = new Shift(null, null, "09:00", "18:00");
        shift.setBreakMinutes(60);
        shift.setGraceMinutes(15);
        shift.setOvertimeAfterMinutes(45);
        shift.setIsDefault(Boolean.FALSE);
        return shift;
    }

    /**
     * Tenant default shift, else the static fallback. The employees-owned
     * per-employee assignment ({@code Employee.shiftId}) is deferred — see class doc.
     */
    public static Shift resolveShift(ShiftRepository shiftRepository, String tenantId) {
        return shiftRepository
                .findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(tenantId, Boolean.TRUE)
                .orElseGet(AttendanceShiftCalculator::fallbackShift);
    }

    public static int hhmmToMinutes(String hhmm) {
        try {
            LocalTime time = LocalTime.parse(hhmm);
            return time.getHour() * 60 + time.getMinute();
        } catch (DateTimeParseException | NullPointerException ex) {
            throw new BusinessException("Shift time must be HH:MM, got: " + hhmm);
        }
    }

    /** True when the shift ends at/after midnight (endTime &lt;= startTime). */
    public static boolean isOvernightShift(Shift shift) {
        return hhmmToMinutes(shift.getEndTime()) <= hhmmToMinutes(shift.getStartTime());
    }

    /** Scheduled length in minutes; overnight ends roll past midnight. */
    public static int shiftDurationMinutes(Shift shift) {
        int start = hhmmToMinutes(shift.getStartTime());
        int end = hhmmToMinutes(shift.getEndTime());
        if (end <= start) {
            end += 24 * 60;
        }
        return end - start;
    }

    /** TS {@code shiftDateForPunch}: post-midnight segment belongs to yesterday's shift. */
    public static LocalDate shiftDateForPunch(LocalDateTime punch, Shift shift) {
        LocalDate wallDate = punch.toLocalDate();
        if (isOvernightShift(shift)
                && punch.getHour() * 60 + punch.getMinute() < hhmmToMinutes(shift.getEndTime())) {
            return wallDate.minusDays(1);
        }
        return wallDate;
    }

    /**
     * TS {@code normalizeOvernightCheckOut}: for overnight shifts a check-out
     * that is not after the check-in rolls forward one day (correction forms
     * submit both punches on the record's calendar date). Callers still
     * validate the result is strictly after the check-in.
     */
    public static LocalDateTime normalizeOvernightCheckOut(LocalDateTime checkIn, LocalDateTime checkOut, Shift shift) {
        if (!isOvernightShift(shift) || checkOut.isAfter(checkIn)) {
            return checkOut;
        }
        return checkOut.plusDays(1);
    }

    /** Scheduled shift end for a shift date; overnight ends roll to the next calendar day. */
    public static LocalDateTime scheduledShiftEnd(Shift shift, LocalDate shiftDate) {
        LocalDateTime end = LocalDateTime.of(shiftDate, LocalTime.parse(shift.getEndTime()));
        return isOvernightShift(shift) ? end.plusDays(1) : end;
    }

    /**
     * V13 auto check-out candidate for an open record (check-in present, no
     * check-out) whose day is closed. Pure math only — callers own the guards
     * (day closed, not BIOMETRIC-sourced, candidate not in the future) and
     * apply the result through the existing atomic check-out claim, so raw
     * punches are never overwritten. Empty when the mode is NONE/null, the
     * stored value is missing/malformed (legacy rows), or the candidate would
     * not be strictly after the check-in.
     */
    public static Optional<LocalDateTime> computeAutoCheckOut(Shift shift, LocalDate shiftDate, LocalDateTime checkIn) {
        if (shift == null || shiftDate == null || checkIn == null) {
            return Optional.empty();
        }
        AutoCheckOutMode mode = shift.getAutoCheckOutMode() == null ? AutoCheckOutMode.NONE : shift.getAutoCheckOutMode();
        return switch (mode) {
            case NONE -> Optional.empty();
            case AT_SHIFT_END -> {
                LocalDateTime candidate = scheduledShiftEnd(shift, shiftDate);
                yield candidate.isAfter(checkIn) ? Optional.of(candidate) : Optional.empty();
            }
            case FIXED_TIME -> {
                LocalDateTime candidate = parseClockTimeOrNull(shift.getAutoCheckOutValue(), shiftDate);
                if (candidate == null) {
                    yield Optional.empty();
                }
                // An overnight shift's fixed time (e.g. 06:30) belongs to the
                // morning after the shift date, not its early hours.
                if (isOvernightShift(shift) && !candidate.isAfter(checkIn)) {
                    candidate = candidate.plusDays(1);
                }
                yield candidate.isAfter(checkIn) ? Optional.of(candidate) : Optional.empty();
            }
            case AFTER_DURATION -> {
                Integer minutes = parseDurationMinutesOrNull(shift.getAutoCheckOutValue());
                yield minutes == null
                        ? Optional.empty()
                        : Optional.of(checkIn.plusMinutes(minutes));
            }
        };
    }

    /**
     * Validates and normalizes an auto check-out (mode, value) pair on merged
     * create/patch values. NONE/AT_SHIFT_END always normalize the value to
     * null; FIXED_TIME requires an HH:MM value; AFTER_DURATION requires a
     * minutes value in 1..1440 (the DB CHECK pins the same shapes).
     */
    public static String normalizeAutoCheckOut(AutoCheckOutMode mode, String value) {
        AutoCheckOutMode effectiveMode = mode == null ? AutoCheckOutMode.NONE : mode;
        if (effectiveMode == AutoCheckOutMode.NONE || effectiveMode == AutoCheckOutMode.AT_SHIFT_END) {
            return null;
        }
        if (value == null || value.isBlank()) {
            throw new BusinessException("autoCheckOutValue is required for mode " + effectiveMode + ".");
        }
        String trimmed = value.trim();
        if (effectiveMode == AutoCheckOutMode.FIXED_TIME) {
            try {
                LocalTime.parse(trimmed);
            } catch (DateTimeParseException ex) {
                throw new BusinessException("autoCheckOutValue must be HH:MM for FIXED_TIME, got: " + value);
            }
            return trimmed;
        }
        Integer minutes = parseDurationMinutesOrNull(trimmed);
        if (minutes == null) {
            throw new BusinessException(
                    "autoCheckOutValue must be minutes between 1 and 1440 for AFTER_DURATION, got: " + value);
        }
        return trimmed;
    }

    /**
     * Merged-value validation for the V13 shift fields that bean validation
     * cannot pair up: core window endpoints must differ when both present,
     * and the half-day threshold must not exceed the expected hours.
     */
    public static void validateShiftManagementFields(
            String coreStartTime, String coreEndTime, Integer expectedHoursMinutes, Integer halfDayThresholdMinutes) {
        if (coreStartTime != null && coreStartTime.equals(coreEndTime)) {
            throw new BusinessException("Core end time must differ from core start time.");
        }
        if (halfDayThresholdMinutes != null
                && expectedHoursMinutes != null
                && halfDayThresholdMinutes > expectedHoursMinutes) {
            throw new BusinessException("Half-day threshold must not exceed expected hours.");
        }
    }

    /** Tenant-settings convention for weekly off days: dedupe + sort, each 0..6; null/empty -&gt; null (inherit). */
    public static Integer[] normalizeWeeklyOffDays(List<Integer> weeklyOffDays) {
        if (weeklyOffDays == null || weeklyOffDays.isEmpty()) {
            return null;
        }
        List<Integer> normalized = weeklyOffDays.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        for (Integer day : normalized) {
            if (day < 0 || day > 6) {
                throw new BusinessException("weeklyOffDays entries must be between 0 and 6.");
            }
        }
        return normalized.isEmpty() ? null : normalized.toArray(new Integer[0]);
    }

    private static LocalDateTime parseClockTimeOrNull(String hhmm, LocalDate date) {
        if (hhmm == null || hhmm.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.of(date, LocalTime.parse(hhmm.trim()));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static Integer parseDurationMinutesOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int minutes = Integer.parseInt(value.trim());
            return minutes >= 1 && minutes <= 1440 ? minutes : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * TS {@code attendanceFromShift}. {@code checkOut} may be null (check-in
     * path): workedMinutes is then null and overtime 0, exactly as in TS.
     */
    public static Facts attendanceFromShift(Shift shift, LocalDateTime checkIn, LocalDateTime checkOut) {
        int graceMinutes = shift.getGraceMinutes() != null ? shift.getGraceMinutes() : 15;

        LocalDate scheduledDate = checkIn.toLocalDate();
        if (isOvernightShift(shift)
                && checkIn.getHour() * 60 + checkIn.getMinute() < hhmmToMinutes(shift.getEndTime())) {
            // Post-midnight punch belongs to yesterday's shift, whose start
            // was yesterday evening — otherwise a 01:00 arrival on a
            // 22:00–06:00 shift would compare against today's 22:00.
            scheduledDate = scheduledDate.minusDays(1);
        }
        LocalDateTime scheduledStart = LocalDateTime.of(scheduledDate, LocalTime.parse(shift.getStartTime()));

        long lateRawMinutes = Math.floorDiv(Duration.between(scheduledStart, checkIn).toMillis(), 60_000L);
        long lateBeyondGrace = lateRawMinutes > 0 ? lateRawMinutes - graceMinutes : 0;
        boolean isLate = lateBeyondGrace > 0;

        Integer workedMinutes = null;
        int overtimeMinutes = 0;
        if (checkOut != null) {
            long rawWorked = Math.floorDiv(Duration.between(checkIn, checkOut).toMillis(), 60_000L);
            int breakMinutes = shift.getBreakMinutes() != null ? shift.getBreakMinutes() : 60;
            workedMinutes = (int) Math.max(0, rawWorked - breakMinutes);
            int overtimeAfter =
                    shift.getOvertimeAfterMinutes() != null ? shift.getOvertimeAfterMinutes() : 45;
            long over = rawWorked - shiftDurationMinutes(shift);
            overtimeMinutes = over > overtimeAfter ? (int) over : 0;
        }

        return new Facts(
                isLate ? AttendanceStatus.LATE : AttendanceStatus.PRESENT,
                isLate ? (int) lateBeyondGrace : 0,
                workedMinutes,
                overtimeMinutes);
    }

    /**
     * Punch zone: the actor context's tenant zone when present and valid,
     * otherwise the injected Clock's zone. The TS tenant-row timezone lookup
     * ({@code Tenant.timezone}) belongs to the tenant/auth integrator and is
     * deferred — never the JVM default zone implicitly beyond the Clock bean.
     */
    public static ZoneId resolveZone(String timezone, Clock clock) {
        if (timezone != null && !timezone.isBlank()) {
            try {
                return ZoneId.of(timezone.trim());
            } catch (RuntimeException ex) {
                throw new BusinessException("Invalid timezone: " + timezone);
            }
        }
        return clock.getZone();
    }

    public static LocalDateTime nowInZone(Clock clock, ZoneId zone) {
        return LocalDateTime.ofInstant(clock.instant(), zone);
    }

    /**
     * Tenant business zone for date-window decisions ("today", default
     * month, auto-check-out bounds). Uses the host-resolved tenant's IANA
     * zone when it matches {@code tenantId}; otherwise falls back to the
     * injected clock's zone (unit tests / background work without a request
     * context). The clock itself is UTC in production, so without this a
     * UTC+5:30 tenant would see the previous day until 05:30 local time.
     */
    public static ZoneId businessZone(String tenantId, Clock clock) {
        return TenantContextHolder.get()
                .filter(ctx -> tenantId == null || tenantId.equals(ctx.tenantId()))
                .map(TenantContext::timezone)
                .orElseGet(() -> clock == null ? ZoneId.of("UTC") : clock.getZone());
    }

    /** Current date in the tenant's business zone (see {@link #businessZone}). */
    public static LocalDate businessToday(String tenantId, Clock clock) {
        return LocalDate.now(clock.withZone(businessZone(tenantId, clock)));
    }

    /** Current wall-clock time in the tenant's business zone (see {@link #businessZone}). */
    public static LocalDateTime businessNow(String tenantId, Clock clock) {
        return nowInZone(clock, businessZone(tenantId, clock));
    }

    static String requireTenantId(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new BusinessException("Tenant context is required.");
        }
        return tenantId;
    }

    static String requireEmployeeId(String employeeId) {
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException("Employee context is required.");
        }
        return employeeId;
    }

    /** Record mapping without employee enrichment (names null). */
    static AttendanceRecordDTO toRecordDTO(AttendanceRecord record) {
        return toRecordDTO(record, null, null);
    }

    /** Record mapping with employees-module display facts (nulls when unknown). */
    static AttendanceRecordDTO toRecordDTO(AttendanceRecord record, String employeeName, String employeeCode) {
        return new AttendanceRecordDTO(
                record.getId(),
                record.getEmployeeId(),
                employeeName,
                employeeCode,
                record.getDate(),
                record.getCheckIn(),
                record.getCheckOut(),
                record.getWorkedMinutes(),
                record.getStatus(),
                record.getLateMinutes(),
                record.getOvertimeMinutes(),
                record.getCorrectionStatus(),
                record.getSource(),
                record.getCheckInLatitude(),
                record.getCheckInLongitude(),
                record.getCheckInAccuracyMeters(),
                record.getCheckOutLatitude(),
                record.getCheckOutLongitude(),
                record.getCheckOutAccuracyMeters());
    }

    /** Correction mapping without employee enrichment (name null). */
    static AttendanceCorrectionDTO toCorrectionDTO(AttendanceCorrection correction, LocalDate attendanceDate) {
        return toCorrectionDTO(correction, attendanceDate, null, null, null);
    }

    /** Same mapping plus approval-chain progress (intermediate decision response). */
    static AttendanceCorrectionDTO toCorrectionDTO(AttendanceCorrection correction, LocalDate attendanceDate,
                                                   Boolean pendingApproval, Integer nextLevel) {
        return toCorrectionDTO(correction, attendanceDate, pendingApproval, nextLevel, null);
    }

    /** Full mapping with the employees-module display name (null when unknown). */
    static AttendanceCorrectionDTO toCorrectionDTO(AttendanceCorrection correction, LocalDate attendanceDate,
                                                   Boolean pendingApproval, Integer nextLevel,
                                                   String employeeName) {
        return new AttendanceCorrectionDTO(
                correction.getId(),
                correction.getAttendanceId(),
                correction.getEmployeeId(),
                employeeName,
                attendanceDate,
                correction.getRequestedCheckIn(),
                correction.getRequestedCheckOut(),
                correction.getReason(),
                correction.getStatus(),
                correction.getReviewNote(),
                correction.getCreatedAt(),
                pendingApproval,
                nextLevel,
                correction.getEvidenceUrl());
    }

    static ShiftDTO toShiftDTO(Shift shift, Integer assignedCount) {
        return new ShiftDTO(
                shift.getId(),
                shift.getName(),
                shift.getStartTime(),
                shift.getEndTime(),
                shift.getBreakMinutes(),
                shift.getGraceMinutes(),
                shift.getOvertimeAfterMinutes(),
                shift.getIsDefault(),
                shift.getTenantId(),
                shift.getCreatedAt(),
                shift.getUpdatedAt(),
                assignedCount,
                shift.getShiftType(),
                shift.getCoreStartTime(),
                shift.getCoreEndTime(),
                shift.getAutoCheckOutMode(),
                shift.getAutoCheckOutValue(),
                shift.getExpectedHoursMinutes(),
                shift.getHalfDayThresholdMinutes(),
                shift.getWeeklyOffDays() == null ? null : List.copyOf(Arrays.asList(shift.getWeeklyOffDays())));
    }

    static HolidayDTO toHolidayDTO(Holiday holiday) {
        return new HolidayDTO(
                holiday.getId(),
                holiday.getName(),
                holiday.getDate(),
                holiday.getType(),
                holiday.getTenantId(),
                holiday.getCreatedAt(),
                holiday.getUpdatedAt());
    }
}
