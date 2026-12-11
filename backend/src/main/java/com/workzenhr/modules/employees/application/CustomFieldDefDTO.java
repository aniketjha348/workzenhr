package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Custom field definition wire shape (V24; {@code section} additive in
 * round 3). {@code options} is the parsed SELECT option list (null for every
 * other field type). {@code entityType} is always {@code EMPLOYEE} in v1.
 * {@code section} is the presentation grouping label (V33): null means no
 * explicit section (clients fall back to a default "Details" heading).
 */
public record CustomFieldDefDTO(
        String id,
        String entityType,
        String fieldKey,
        String label,
        String fieldType,
        List<String> options,
        boolean required,
        boolean sensitive,
        Integer sortOrder,
        boolean active,
        String section) {

    /** Pre-round-3 shape: {@code section} defaults to null (no grouping). */
    public CustomFieldDefDTO(String id,
                             String entityType,
                             String fieldKey,
                             String label,
                             String fieldType,
                             List<String> options,
                             boolean required,
                             boolean sensitive,
                             Integer sortOrder,
                             boolean active) {
        this(id, entityType, fieldKey, label, fieldType, options, required, sensitive, sortOrder,
                active, null);
    }
}
