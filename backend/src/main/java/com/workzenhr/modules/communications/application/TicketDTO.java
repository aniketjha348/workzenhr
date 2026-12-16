package com.workzenhr.modules.communications.application;

import java.time.Instant;

/** Mirrors TS {@code TicketDTO} (types.ts). */
public record TicketDTO(
        String id,
        int code,
        String subject,
        String body,
        String category,
        String priority,
        String status,
        String requesterEmployeeId,
        String requesterName,
        String requesterCode,
        String assigneeEmail,
        String resolution,
        Instant resolvedAt,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt) {
}
