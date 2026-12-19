package com.workzenhr.modules.communications.application;

import java.util.List;

/** Aggregated reactions after a toggle. */
public record ReactionSummaryResponse(List<AnnouncementReactionDTO> reactions) {

    public ReactionSummaryResponse {
        reactions = reactions == null ? List.of() : List.copyOf(reactions);
    }
}
