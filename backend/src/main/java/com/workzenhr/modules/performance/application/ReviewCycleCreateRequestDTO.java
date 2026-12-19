package com.workzenhr.modules.performance.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Launch body for a review cycle (issue #113): a template, a period, the
 * participants and optional per-stage due dates ({@code YYYY-MM-DD}).
 */
public record ReviewCycleCreateRequestDTO(
        @NotBlank @Size(min = 2, max = 160) String name,
        @NotBlank @Size(max = 255) String templateId,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "periodStart must be YYYY-MM-DD")
        String periodStart,
        @NotBlank @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "periodEnd must be YYYY-MM-DD")
        String periodEnd,
        @NotEmpty List<@Valid CycleParticipantInputDTO> participants,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String selfDueDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String managerDueDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String calibrationDueDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String shareDueDate,
        @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$") String acknowledgeDueDate
) {
}
