package com.workzenhr.modules.lifecycle.application;

/**
 * Candidate-facing field review on a preboarding record (B10 correction
 * loop). The HR comment is the correction instruction and is candidate-visible
 * by design; internal bookkeeping (review/raiser/resolver ids, resolution
 * notes, timestamps) stays on the HR side.
 */
public record PublicFieldReviewDto(
        String fieldName,
        String comment,
        String status) {
}
