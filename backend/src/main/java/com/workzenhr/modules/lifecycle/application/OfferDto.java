package com.workzenhr.modules.lifecycle.application;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Offer response row. {@code status} is the EFFECTIVE status (a SENT offer
 * past {@code expiresAt} reads EXPIRED — lazy expiry, Zoho parity);
 * the reserved {@code responseTokenHash} is never exposed.
 */
public record OfferDto(
        String id,
        String candidateRef,
        String employeeId,
        String candidateName,
        String candidateEmail,
        String jobTitle,
        String templateId,
        String templateSnapshot,
        String issuedLetterRequestId,
        String compSummary,
        String compDetail,
        String payScheduleType,
        BigDecimal payScheduleAmount,
        String currency,
        String joiningDate,
        String status,
        String esignStatus,
        String esignEnvelopeId,
        String esignSignedDocumentId,
        Instant expiresAt,
        Instant respondedAt,
        String respondedBy,
        String responseNote,
        String supersedesId,
        String createdBy,
        Instant createdAt,
        Instant updatedAt) {
}
