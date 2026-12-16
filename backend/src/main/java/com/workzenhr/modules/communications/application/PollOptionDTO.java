package com.workzenhr.modules.communications.application;

/** Mirrors TS {@code PollOptionDTO} (types.ts). */
public record PollOptionDTO(
        String id,
        String label,
        long votes) {
}
