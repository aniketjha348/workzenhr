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
        String myVoteOptionId,
        List<AudienceTargetDTO> audienceTargets) {

    public PollDTO {
        audienceTargets = audienceTargets == null ? List.of() : List.copyOf(audienceTargets);
    }

    /** Source-compatible constructor for callers that predate custom audiences. */
    public PollDTO(String id, String question, String description, String status, String audience,
                   String departmentId, String departmentName, boolean anonymous, String createdByEmail,
                   Instant closesAt, Instant createdAt, List<PollOptionDTO> options, long totalVotes,
                   String myVoteOptionId) {
        this(id, question, description, status, audience, departmentId, departmentName, anonymous,
                createdByEmail, closesAt, createdAt, options, totalVotes, myVoteOptionId, List.of());
    }
}
