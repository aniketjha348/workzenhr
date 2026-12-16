package com.workzenhr.modules.attendance.domain;

/** Lifecycle of a {@code ShiftSwapRequest}: PENDING -&gt; APPROVED | REJECTED (terminal). */
public enum ShiftSwapStatus {
    PENDING,
    APPROVED,
    REJECTED
}
