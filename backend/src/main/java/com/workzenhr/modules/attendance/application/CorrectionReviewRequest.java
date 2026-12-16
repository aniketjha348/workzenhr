package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Mirrors TS {@code CorrectionReviewSchema}: action is the lowercase wire
 * value "approve" | "reject" (kept as String; mapped to CorrectionStatus by
 * the service).
 */
public record CorrectionReviewRequest(
        @NotBlank @Pattern(regexp = "approve|reject") String action,
        @Size(max = 400) String note) {
}
