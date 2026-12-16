package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Regenerate an offer (Zoho withdraw/regenerate): creates a NEW DRAFT row
 * linked by {@code supersedesId} to the source (which moves to WITHDRAWN
 * when it was DRAFT/SENT). Non-null fields override the copied values.
 * An empty body regenerates an identical copy.
 */
public record OfferRegenerateRequestDto(
        @Size(max = 1000) String compSummary,
        @Size(max = 10000) String compDetail,
        @Pattern(regexp = "ANNUAL|MONTHLY|DAILY|HOURLY") String payScheduleType,
        @DecimalMin("0") BigDecimal payScheduleAmount,
        @Email @Size(max = 255) String candidateEmail,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String joiningDate,
        Instant expiresAt) {
}
