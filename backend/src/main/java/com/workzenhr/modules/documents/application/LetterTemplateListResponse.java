package com.workzenhr.modules.documents.application;

import java.util.List;

/** TS templates list route returns {@code ok({ rows })}. */
public record LetterTemplateListResponse(List<LetterTemplateDTO> rows) {

    public LetterTemplateListResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
