package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;

/**
 * Preview a correction's effect without persisting it: the same effective-pair
 * validation as create (future punches, overnight normalization, record-date
 * window) followed by a dry-run of the shift math. {@code reason} is not
 * needed because nothing is written.
 */
public record CorrectionPreviewRequest(
        @NotBlank String attendanceId,
        LocalDateTime requestedCheckIn,
        LocalDateTime requestedCheckOut) {
}
