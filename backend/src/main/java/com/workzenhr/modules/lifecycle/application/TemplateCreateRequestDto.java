package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code TemplateCreateSchema} in {@code validators/template.schema.ts}. */
public record TemplateCreateRequestDto(
        @NotBlank @Pattern(regexp = "ONBOARDING|EXIT") String kind,
        @NotBlank @Size(min = 1, max = 120) String title,
        @Size(max = 500) String description,
        @Pattern(regexp = "HR|IT|ADMIN|FINANCE|MANAGER") String category,
        @Min(-365) @Max(365) Integer offsetDays,
        Boolean active,
        @Size(max = 64) String departmentId,
        @Size(max = 64) String designationId,
        @Size(max = 64) String locationId,
        @Pattern(regexp = "FULL_TIME|PART_TIME|CONTRACT|INTERN") String employmentType,
        Boolean mandatory,
        @Min(0) @Max(365) Integer remindBeforeDays,
        @Size(max = 64) String dependsOnTemplateId) {

    /** Legacy arity (pre-V14). */
    public TemplateCreateRequestDto(String kind, String title, String description, String category,
                                    Integer offsetDays, Boolean active) {
        this(kind, title, description, category, offsetDays, active,
                null, null, null, null, null, null, null);
    }
}
