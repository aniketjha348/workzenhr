package com.workzenhr.modules.attendance.biometric.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.workzenhr.modules.attendance.biometric.application.PunchInterpreter.DayState;
import com.workzenhr.modules.attendance.biometric.domain.PunchKind;
import com.workzenhr.modules.attendance.biometric.domain.PunchPolicy;
import org.junit.jupiter.api.Test;

class PunchInterpreterTest {

    @Test
    void explicitVendorKindsAlwaysWin() {
        DayState closed = new DayState(true, false, true, 2);
        assertThat(PunchInterpreter.interpret(PunchKind.CHECK_IN, PunchPolicy.EXPLICIT_ONLY, closed))
                .isEqualTo(PunchKind.CHECK_IN);
        assertThat(PunchInterpreter.interpret(PunchKind.CHECK_OUT, PunchPolicy.ALTERNATING, closed))
                .isEqualTo(PunchKind.CHECK_OUT);
    }

    @Test
    void explicitOnlyLeavesUnknownUnknown() {
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, PunchPolicy.EXPLICIT_ONLY, new DayState(false, false, false, 0)))
                .isEqualTo(PunchKind.UNKNOWN);
    }

    @Test
    void firstInThenOutFollowsDayState() {
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, PunchPolicy.FIRST_IN_THEN_OUT, new DayState(false, false, false, 0)))
                .isEqualTo(PunchKind.CHECK_IN);
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, PunchPolicy.FIRST_IN_THEN_OUT, new DayState(true, true, false, 1)))
                .isEqualTo(PunchKind.CHECK_OUT);
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, PunchPolicy.FIRST_IN_THEN_OUT, new DayState(true, false, true, 2)))
                .isEqualTo(PunchKind.UNKNOWN);
    }

    @Test
    void alternatingUsesPriorAppliedCountParity() {
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, PunchPolicy.ALTERNATING, new DayState(false, false, false, 0)))
                .isEqualTo(PunchKind.CHECK_IN);
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, PunchPolicy.ALTERNATING, new DayState(true, true, false, 1)))
                .isEqualTo(PunchKind.CHECK_OUT);
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, PunchPolicy.ALTERNATING, new DayState(true, false, true, 4)))
                .isEqualTo(PunchKind.CHECK_IN);
    }

    @Test
    void nullPolicyDefaultsToFirstInThenOut() {
        assertThat(PunchInterpreter.interpret(PunchKind.UNKNOWN, null, new DayState(false, false, false, 0)))
                .isEqualTo(PunchKind.CHECK_IN);
    }
}
