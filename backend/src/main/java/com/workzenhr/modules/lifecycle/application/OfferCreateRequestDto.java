package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Create an offer (DRAFT) from a documents letter template. The template is
 * referenced by id string; its frozen snapshot is resolved through
 * {@code LetterTemplateSnapshotPort} when an adapter is configured, else the
 * caller-supplied {@code templateSnapshot} is stored verbatim. Letter
 * rendering itself stays in the documents module (integration point:
 * {@code issuedLetterRequestId}).
 */
public record OfferCreateRequestDto(
        @Size(max = 255) String candidateRef,
        @Size(max = 64) String employeeId,
        @Size(max = 255) String candidateName,
        @Email @Size(max = 255) String candidateEmail,
        @Size(max = 255) String jobTitle,
        @Size(max = 255) String templateId,
        @Size(max = 100000) String templateSnapshot,
        @Size(max = 64) String issuedLetterRequestId,
        @Size(max = 1000) String compSummary,
        @Size(max = 10000) String compDetail,
        @Pattern(regexp = "ANNUAL|MONTHLY|DAILY|HOURLY") String payScheduleType,
        @DecimalMin("0") BigDecimal payScheduleAmount,
        @Size(max = 8) String currency,
        @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String joiningDate,
        Instant expiresAt) {
}
