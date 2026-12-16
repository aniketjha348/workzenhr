package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * One employee custom-field entry: the active definition joined with the
 * employee's current value (V24; {@code section} additive in round 3).
 * {@code value} is typed by {@code fieldType} — String for
 * TEXT/TEXTAREA/SELECT, a JSON number for NUMBER, a {@code YYYY-MM-DD}
 * string for DATE, a JSON boolean for BOOLEAN — and is null when the
 * employee has no value. {@code hasValue} reports whether a value row
 * exists so clients can distinguish "not set" from a masked value.
 * {@code section} is the definition's presentation grouping label (V33):
 * null means no explicit section (clients fall back to a default "Details"
 * heading). List ordering remains the backend's (sortOrder, fieldKey);
 * clients group by {@code section}.
 *
 * <p>Sensitive masking: when the definition is sensitive, a value exists and
 * the caller lacks {@code employees:read_salary}, {@code value} is null and
 * {@code masked} is true. There is no request option to disable masking.
 */
public record CustomFieldValueDTO(
        String fieldDefId,
        String fieldKey,
        String label,
        String fieldType,
        List<String> options,
        boolean required,
        boolean sensitive,
        Object value,
        boolean masked,
        boolean hasValue,
        String section) {

    /** Pre-round-3 shape: {@code section} defaults to null (no grouping). */
    public CustomFieldValueDTO(String fieldDefId,
                               String fieldKey,
                               String label,
                               String fieldType,
                               List<String> options,
                               boolean required,
                               boolean sensitive,
                               Object value,
                               boolean masked,
                               boolean hasValue) {
        this(fieldDefId, fieldKey, label, fieldType, options, required, sensitive, value, masked,
                hasValue, null);
    }
}
