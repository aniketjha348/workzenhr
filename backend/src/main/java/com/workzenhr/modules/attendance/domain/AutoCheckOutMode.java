package com.workzenhr.modules.attendance.domain;

/**
 * How a missing check-out is closed when the attendance day is closed
 * (Zoho auto check-out, Sep 2026). {@code autoCheckOutValue} semantics by
 * mode: FIXED_TIME -&gt; "HH:MM" clock time; AFTER_DURATION -&gt; minutes after
 * check-in as text (1..1440); AT_SHIFT_END/NONE -&gt; value is null.
 */
public enum AutoCheckOutMode {
    NONE,
    FIXED_TIME,
    AFTER_DURATION,
    AT_SHIFT_END
}
