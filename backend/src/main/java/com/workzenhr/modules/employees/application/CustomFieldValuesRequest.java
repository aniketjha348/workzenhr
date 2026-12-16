package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * PUT payload for employee custom-field values (V24): a map of
 * {@code fieldKey -> raw value}. Raw values arrive as JSON strings, numbers
 * or booleans and are validated/coerced server-side against the definition's
 * field type (see {@code CustomFieldServiceImpl} type matrix):
 * <ul>
 *   <li>TEXT — string, stored trimmed, max 255 chars.</li>
 *   <li>TEXTAREA — string, stored trimmed, max 2000 chars.</li>
 *   <li>NUMBER — JSON number or numeric string, stored numeric(19,4)
 *       (rounded half-up to 4 decimal places; max 15 integer digits).</li>
 *   <li>DATE — {@code YYYY-MM-DD} string, must be a real calendar date.</li>
 *   <li>BOOLEAN — JSON boolean or {@code "true"}/{@code "false"} string.</li>
 *   <li>SELECT — string equal to one of the definition's options.</li>
 * </ul>
 * An entry value of {@code null} (or a blank string) clears that field by
 * deleting its value row; clearing a required field is rejected. Only the
 * supplied keys are touched (partial upsert).
 */
public record CustomFieldValuesRequest(
        @NotNull Map<String, Object> values) {
}
