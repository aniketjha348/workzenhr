package com.workzenhr.modules.employees.application;

import java.util.List;

/** GET /employees/options payload: {@code { rows }}. */
public record EmployeeOptionsResponse(List<EmployeeOptionDTO> rows) {

    public EmployeeOptionsResponse {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
