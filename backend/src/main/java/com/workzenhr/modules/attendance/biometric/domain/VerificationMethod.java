package com.workzenhr.modules.attendance.biometric.domain;

/** How the employee was identified at the device. */
public enum VerificationMethod {
        FINGERPRINT,
        FACE,
        CARD,
        PIN,
        FACE_OR_CARD,
        UNKNOWN
}
