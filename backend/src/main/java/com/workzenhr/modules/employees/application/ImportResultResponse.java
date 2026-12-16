package com.workzenhr.modules.employees.application;

import java.util.List;

/** POST /employees/import payload: {@code { created, failed[{row,error}] }}. */
public record ImportResultResponse(int created, List<ImportRowErrorDTO> failed) {

    public ImportResultResponse {
        failed = failed == null ? List.of() : List.copyOf(failed);
    }
}
