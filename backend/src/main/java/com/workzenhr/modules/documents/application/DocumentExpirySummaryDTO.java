package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Admin expiry worklist (issue #116): non-overlapping buckets so the counts
 * add up to {@code rows.size()} (the register is capped at 500 visible rows
 * per call; see DocumentExpiryServiceImpl).
 */
public record DocumentExpirySummaryDTO(
        int expired,
        int dueIn7Days,
        int dueIn30Days,
        int dueIn60Days,
        List<DocumentExpiryRowDTO> rows) {

    public DocumentExpirySummaryDTO {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
