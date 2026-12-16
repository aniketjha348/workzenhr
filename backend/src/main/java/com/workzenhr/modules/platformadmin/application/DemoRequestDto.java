package com.workzenhr.modules.platformadmin.application;

import java.time.Instant;

/** Full demo-request view returned by {@code PATCH /api/v1/platform/demo-requests/{id}}. */
public record DemoRequestDto(
        String id,
        String name,
        String email,
        String company,
        String companySize,
        String message,
        String status,
        Boolean legalHold,
        Instant createdAt) {
}
