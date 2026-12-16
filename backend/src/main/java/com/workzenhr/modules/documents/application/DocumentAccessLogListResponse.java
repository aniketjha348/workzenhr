package com.workzenhr.modules.documents.application;

import java.util.List;

/** TS access-logs route returns {@code ok({ rows })} — latest 50 rows. */
public record DocumentAccessLogListResponse(List<DocumentAccessLogDTO> rows) {

    public DocumentAccessLogListResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
