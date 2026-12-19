package com.workzenhr.modules.performance.application;

/** One rating bucket of the calibration distribution, half-open [min,max). */
public record RatingBucketDTO(
        String label,
        double minInclusive,
        double maxExclusive,
        int count,
        double pct
) {
}
