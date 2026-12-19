package com.workzenhr.modules.performance.application;

/** Per-relation 360 rollup, shown only when that relation has enough responses. */
public record FeedbackRelationSummaryDTO(
        String relation,
        int count,
        Double averageRating
) {
}
