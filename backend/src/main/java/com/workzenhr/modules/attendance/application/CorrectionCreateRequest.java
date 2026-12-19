package com.workzenhr.modules.attendance.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/**
 * Mirrors TS {@code CorrectionCreateSchema}: at least one of
 * requestedCheckIn/requestedCheckOut must be present (service-side refine,
 * as in TS). The frontend sends ISO-8601 instants (toISOString, with Z);
 * see the timezone TODO in docs/modules/attendance.md.
 */
public record CorrectionCreateRequest(
        @NotBlank String attendanceId,
        LocalDateTime requestedCheckIn,
        LocalDateTime requestedCheckOut,
        @NotBlank @Size(min = 3, max = 400) String reason,
        @Size(max = 500) String evidenceUrl) {

    /** Pre-evidence payload shape (callers that do not attach evidence). */
    public CorrectionCreateRequest(String attendanceId, LocalDateTime requestedCheckIn,
                                   LocalDateTime requestedCheckOut, String reason) {
        this(attendanceId, requestedCheckIn, requestedCheckOut, reason, null);
    }
}
