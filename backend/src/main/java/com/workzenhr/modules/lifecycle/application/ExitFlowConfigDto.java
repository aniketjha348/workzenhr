package com.workzenhr.modules.lifecycle.application;

import java.time.Instant;

/** Exit-flow config row (one active per exit type per tenant). */
public record ExitFlowConfigDto(
        String id,
        String exitType,
        String name,
        String clearanceSteps,
        Boolean isActive,
        String createdBy,
        Instant createdAt,
        Instant updatedAt) {
}
