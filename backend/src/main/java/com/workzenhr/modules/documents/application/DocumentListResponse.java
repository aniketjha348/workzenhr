package com.workzenhr.modules.documents.application;

import java.util.List;

/** Paged register payload: TS {@code listDocumentsForActor} returns {@code { rows, total, page, pageSize }}. */
public record DocumentListResponse(List<DocumentDTO> rows, long total, int page, int pageSize) {

    public DocumentListResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
