package com.workzenhr.modules.employees.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** HR decision on a profile change request: {@code action} = approve | reject. */
public record ProfileChangeDecisionRequest(
        @NotBlank String action,
        @Size(max = 1000) String note) {
}
