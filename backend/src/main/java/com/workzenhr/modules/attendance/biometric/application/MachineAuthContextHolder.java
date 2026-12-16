package com.workzenhr.modules.attendance.biometric.application;

import java.util.Optional;

/** Thread-local holder for the token-derived machine identity (Wave BF), cleared by the filter in a finally. */
public final class MachineAuthContextHolder {

    private static final ThreadLocal<MachineAuthContext> CURRENT = new ThreadLocal<>();

    private MachineAuthContextHolder() {
    }

    public static void set(MachineAuthContext context) {
        if (context == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(context);
        }
    }

    public static Optional<MachineAuthContext> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static void clear() {
        CURRENT.remove();
    }
}
