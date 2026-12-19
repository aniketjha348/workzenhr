package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * Stage vocabulary of a review cycle (issue #113). The cycle walks
 * {@link #SELF} → {@link #MANAGER} → {@link #CALIBRATION} → {@link #SHARE} →
 * {@link #ACKNOWLEDGE} → {@link #CLOSED}; a participant additionally ends in
 * {@link #DONE} after acknowledging.
 */
public final class CycleStage {

    public static final String SELF = "SELF";
    public static final String MANAGER = "MANAGER";
    public static final String CALIBRATION = "CALIBRATION";
    public static final String SHARE = "SHARE";
    public static final String ACKNOWLEDGE = "ACKNOWLEDGE";
    public static final String CLOSED = "CLOSED";
    public static final String DONE = "DONE";

    private static final List<String> ORDER =
            List.of(SELF, MANAGER, CALIBRATION, SHARE, ACKNOWLEDGE, CLOSED);

    private CycleStage() {
    }

    public static List<String> order() {
        return ORDER;
    }

    public static int index(String stage) {
        return ORDER.indexOf(stage);
    }

    /** The next cycle stage, or null when already CLOSED / unknown. */
    public static String next(String stage) {
        int index = index(stage);
        if (index < 0 || index >= ORDER.size() - 1) {
            return null;
        }
        return ORDER.get(index + 1);
    }

    /** True when {@code stage} is at or after {@code minimum} in the sequence. */
    public static boolean atLeast(String stage, String minimum) {
        return index(stage) >= index(minimum);
    }
}
