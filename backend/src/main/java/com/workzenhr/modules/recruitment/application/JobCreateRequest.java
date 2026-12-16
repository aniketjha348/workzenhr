package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code JobCreateSchema} ({@code validators/job.schema.ts}). The cross-field salary-band
 * refine cannot be expressed as a field constraint; the service impl must also enforce
 * {@code RecruitmentLogic.isValidSalaryRange(minSalary, maxSalary)}.
 */
public record JobCreateRequest(
        @NotBlank @Size(min = 3, max = 120) String title,
        @Size(min = 1) String departmentId,
        @Size(max = 120) String location,
        @Pattern(regexp = "FULL_TIME|PART_TIME|CONTRACT|INTERN") String employmentType,
        @Pattern(regexp = "ONSITE|HYBRID|REMOTE") String workMode,
        @NotNull @Min(1) @Max(50) Integer openings,
        @Min(0) Integer minSalary,
        @Min(0) Integer maxSalary,
        @Size(max = 4000) String description) {}
