package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code JobPatchSchema}. All fields optional; explicit {@code null} on
 * {@code departmentId}/{@code location}/{@code minSalary}/{@code maxSalary}/{@code description}
 * means "clear" in TS, whereas a Java record cannot distinguish absent from null — the service
 * impl must treat {@code null} as "no change" except where clearing matters (see docs Risks).
 * The merged salary band (patch + stored row) must be re-validated in the service via
 * {@code RecruitmentLogic.isValidSalaryRange}.
 */
public record JobPatchRequest(
        @Size(min = 3, max = 120) String title,
        @Size(min = 1) String departmentId,
        @Size(max = 120) String location,
        @Pattern(regexp = "FULL_TIME|PART_TIME|CONTRACT|INTERN") String employmentType,
        @Pattern(regexp = "ONSITE|HYBRID|REMOTE") String workMode,
        @Min(1) @Max(50) Integer openings,
        @Min(0) Integer minSalary,
        @Min(0) Integer maxSalary,
        @Size(max = 4000) String description,
        @Pattern(regexp = "OPEN|ON_HOLD|CLOSED") String status) {}
