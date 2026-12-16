package com.workzenhr.modules.attendance.biometric.application;

import com.workzenhr.modules.attendance.biometric.domain.PunchKind;
import com.workzenhr.modules.attendance.biometric.domain.PunchPolicy;

/**
 * Pure punch interpretation (Wave BF): turns a vendor-reported kind + the
 * day state into an effective IN/OUT — or says UNKNOWN (which the event
 * service records as CONFLICT, never applying a guessed direction).
 *
 * <p>Day state is derived by the caller from attendance rows:
 * {@code hasCheckIn} (a check-in exists on the shift date),
 * {@code hasOpenSession} (checked in, not yet checked out),
 * {@code hasCheckOut} (day already closed).
 *
 * <p>Policies:
 * <ul>
 *   <li>{@code EXPLICIT_ONLY} — UNKNOWN stays UNKNOWN.</li>
 *   <li>{@code FIRST_IN_THEN_OUT} — no check-in yet -> IN; open session -> OUT;
 *       day closed -> UNKNOWN (conflict).</li>
 *   <li>{@code ALTERNATING} — counts prior applied punches for the employee on
 *       devices of this policy: even -> IN, odd -> OUT. Stateful and fragile
 *       (a missed punch flips the day); documented last resort.</li>
 * </ul>
 */
public final class PunchInterpreter {

    /** Day state snapshot for one employee+shift-date at interpretation time. */
    public record DayState(boolean hasCheckIn, boolean hasOpenSession, boolean hasCheckOut, long priorAppliedPunches) {
    }

    private PunchInterpreter() {
    }

    public static PunchKind interpret(PunchKind vendorKind, PunchPolicy policy, DayState state) {
        if (vendorKind == PunchKind.CHECK_IN || vendorKind == PunchKind.CHECK_OUT) {
            return vendorKind;
        }
        PunchPolicy effective = policy == null ? PunchPolicy.FIRST_IN_THEN_OUT : policy;
        return switch (effective) {
            case EXPLICIT_ONLY -> PunchKind.UNKNOWN;
            case FIRST_IN_THEN_OUT -> {
                if (!state.hasCheckIn()) {
                    yield PunchKind.CHECK_IN;
                }
                if (state.hasOpenSession()) {
                    yield PunchKind.CHECK_OUT;
                }
                yield PunchKind.UNKNOWN;
            }
            case ALTERNATING -> (state.priorAppliedPunches() % 2L == 0)
                    ? PunchKind.CHECK_IN
                    : PunchKind.CHECK_OUT;
        };
    }
}
