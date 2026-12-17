package com.workzenhr.modules.attendance.domain;

/** Lifecycle of a {@code WfhRequest}: PENDING -&gt; APPROVED | REJECTED | CANCELLED (terminal). */
public enum WfhStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED
}
