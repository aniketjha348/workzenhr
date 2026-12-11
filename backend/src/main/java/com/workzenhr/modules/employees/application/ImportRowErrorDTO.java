package com.workzenhr.modules.employees.application;

/** One failed import row (row = CSV line number, header is row 1). */
public record ImportRowErrorDTO(int row, String error) {
}
