package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Patch payload for a custom field definition (V24; {@code section}
 * additive in round 3); null means no change (Java record limitation, cf.
 * EmployeePatchRequest). {@code fieldKey}, {@code fieldType} and
 * {@code entityType} are immutable identity fields: supplying a different
 * value is rejected, supplying the current value is a no-op. Mutable:
 * {@code label}, {@code options} (SELECT only), {@code required},
 * {@code sensitive}, {@code sortOrder}, {@code active}, {@code section}.
 *
 * <p>{@code section} is the module's first optional-text patch field:
 * {@code null} = unchanged (like every other patch field here), an explicit
 * blank string ({@code ""}/whitespace) = clear to null (the default
 * section), any other value is trimmed and stored (max 255).
 */
public record CustomFieldDefPatchRequest(
        @Size(max = 64) String fieldKey,
        @Size(max = 255) String label,
        @Size(max = 32) String fieldType,
        List<String> options,
        Boolean required,
        Boolean sensitive,
        Integer sortOrder,
        Boolean active,
        String entityType,
        @Size(max = 255) String section) {

    /** Pre-round-3 shape: {@code section} defaults to null (unchanged). */
    public CustomFieldDefPatchRequest(String fieldKey,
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
