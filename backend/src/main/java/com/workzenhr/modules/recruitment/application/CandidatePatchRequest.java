package com.workzenhr.modules.recruitment.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Port of {@code CandidatePatchSchema}. Stage legality ({@code RecruitmentLogic}) and the
 * "createEmployee only when target stage is HIRED" rule are service-level checks, as in TS.
 */
public record CandidatePatchRequest(
        @Pattern(regexp = "APPLIED|SCREENING|INTERVIEW|OFFER|HIRED|REJECTED") String stage,
        @Min(1) @Max(5) Integer rating,
        @Size(max = 4000) String notes,
        @Size(max = 2000) String summary,
        Boolean createEmployee,
        @Size(max = 1000) String tags,
        Boolean talentPool,
        @Size(max = 255) String resumeDocumentId) {}
