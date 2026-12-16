package com.workzenhr.modules.documents.application;

import java.util.List;

/** Paged payload: TS returns {@code { rows, total, page, pageSize }} (defaults page 1, pageSize 20). */
public record LetterRequestListResponse(List<LetterRequestDTO> rows, long total, int page, int pageSize) {

    public LetterRequestListResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
