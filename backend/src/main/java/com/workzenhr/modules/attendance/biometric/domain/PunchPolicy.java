package com.workzenhr.modules.attendance.biometric.domain;

/** How a device's punches are turned into IN/OUT when the vendor does not say. */
public enum PunchPolicy {
        EXPLICIT_ONLY,
        FIRST_IN_THEN_OUT,
        ALTERNATING
}
