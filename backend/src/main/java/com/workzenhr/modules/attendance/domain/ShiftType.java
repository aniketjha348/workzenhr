package com.workzenhr.modules.attendance.domain;

/**
 * Classification of a shift template (Zoho P7). Stored on {@code Shift};
 * overnight behaviour itself continues to derive from start/end times
 * (end &lt;= start) in {@code AttendanceShiftCalculator} — a roster-pattern
 * engine for ROTATING/SPLIT templates is a later slice, not claimed here.
 */
public enum ShiftType {
    FIXED,
    FLEXIBLE,
    ROTATING,
    SPLIT,
    OVERNIGHT
}
