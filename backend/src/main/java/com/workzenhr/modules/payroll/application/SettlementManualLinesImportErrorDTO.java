package com.workzenhr.modules.payroll.application;

/**
 * One failed row of a settlement manual-lines CSV import (Wave V6).
 *
 * <p>Shape mirrors the employees CSV import precedent
 * ({@code ImportRowErrorDTO {row, error}}): {@code row} is the logical CSV
 * row number (header is row 1, so the first data row is row 2), and the
 * human-readable text is carried in {@code message}. Unlike the employees
 * precedent this DTO also names the offending {@code field} (the canonical
 * column name, e.g. {@code "noticePay"} or {@code "employeeId"}) when a
 * single field is at fault; {@code field} is {@code null} for row-level
 * problems that are not tied to one field.
 */
public record SettlementManualLinesImportErrorDTO(int row, String field, String message) {
}
