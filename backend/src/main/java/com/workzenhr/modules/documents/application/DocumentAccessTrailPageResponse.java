package com.workzenhr.modules.documents.application;

import java.util.List;

/** Paginated tenant-wide access trail (issue #116). */
public record DocumentAccessTrailPageResponse(
        List<DocumentAccessTrailRowDTO> rows,
        long total,
        int page,
        int pageSize) {

    public DocumentAccessTrailPageResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
