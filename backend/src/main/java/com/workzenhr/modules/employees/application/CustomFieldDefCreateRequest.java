package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Create payload for a custom field definition (V24; {@code section}
 * additive in round 3). Bean validation is a first line only — the service
 * re-validates every rule (field key shape, field type set, SELECT options)
 * so direct service callers get the same errors. {@code entityType} is
 * optional in v1 and must be {@code EMPLOYEE} when supplied.
 * {@code required}/{@code sensitive} default false, {@code active} defaults
 * true, {@code sortOrder} defaults 0. {@code section} is the optional
 * presentation grouping label (trimmed, max 255): null/blank means no
 * explicit section (stored null).
 */
public record CustomFieldDefCreateRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[a-z][a-z0-9_]*$") String fieldKey,
        @NotBlank @Size(max = 255) String label,
        @NotBlank @Size(max = 32) String fieldType,
        List<String> options,
        Boolean required,
        Boolean sensitive,
        Integer sortOrder,
        Boolean active,
        String entityType,
        @Size(max = 255) String section) {

    /** Pre-round-3 shape: {@code section} defaults to null. */
    public CustomFieldDefCreateRequest(String fieldKey,
                                       String label,
                                       String fieldType,
                                       List<String> options,
                                       Boolean required,
                                       Boolean sensitive,
                                       Integer sortOrder,
                                       Boolean active,
                                       String entityType) {
        this(fieldKey, label, fieldType, options, required, sensitive, sortOrder, active,
                entityType, null);
    }
}
