package com.workzenhr.modules.lifecycle.application;

import java.time.Instant;

/** One HR field-review (correction request) on a preboarding record. */
public record FieldReviewDto(
        String id,
        String preboardingId,
        String fieldName,
        String comment,
        String status,
        String candidateResponse,
        String resolutionNote,
        String raisedBy,
        Instant raisedAt,
        String resolvedBy,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt) {
}
