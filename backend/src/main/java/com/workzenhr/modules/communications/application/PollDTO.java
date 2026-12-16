package com.workzenhr.modules.communications.application;

import java.time.Instant;
import java.util.List;

/** Mirrors TS {@code PollDTO} (types.ts). Voter identities are never included. */
public record PollDTO(
        String id,
        String question,
        String description,
        String status,
        String audience,
        String departmentId,
        String departmentName,
        boolean anonymous,
        String createdByEmail,
        Instant closesAt,
        Instant createdAt,
        List<PollOptionDTO> options,
        long totalVotes,
        String myVoteOptionId) {
}
