package com.workzenhr.modules.employees.application;

import java.util.List;

/** GET /employees payload: {@code { rows, total, page, pageSize }}. */
public record EmployeeListResponse(
        List<EmployeeDTO> rows,
        long total,
        int page,
        int pageSize) {

    public EmployeeListResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
