package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/** Trimmed demo-request view embedded in dashboard/monitoring payloads (no legalHold). */
public record DemoRequestSummaryDto(
        String id,
        String name,
        String email,
        String company,
        String companySize,
        String message,
        String status,
        Instant createdAt) {
}
