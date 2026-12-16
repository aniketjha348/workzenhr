package com.workzenhr.modules.attendance.application;

/**
 * Admin recompute of one open attendance record through the shift's
 * auto check-out mode (V13). Exposed at
 * {@code POST /attendance/records/{id}/auto-checkout} for HR; the punch
 * check-in path applies the same computation to forgotten punch-outs.
 */
public interface AutoCheckoutService {

    AttendanceRecordDTO applyAutoCheckout(ShiftActorContext context, String attendanceRecordId);
}
