package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * ESS payload to propose profile edits (issue #108). Keys must be
 * self-maintained fields (see {@link ProfileChangeField}); unknown keys are
 * rejected rather than silently dropped. A null value clears the field.
 */
public record ProfileChangeRequestCreate(
        @NotEmpty Map<String, String> changes,
        @Size(max = 1000) String note) {
}
