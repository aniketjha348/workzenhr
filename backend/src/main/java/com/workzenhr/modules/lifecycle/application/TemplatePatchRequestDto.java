package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Port of {@code TemplatePatchSchema} in {@code validators/template.schema.ts} (all fields optional). */
public record TemplatePatchRequestDto(
        @Pattern(regexp = "ONBOARDING|EXIT") String kind,
        @Size(min = 1, max = 120) String title,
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
    public TemplatePatchRequestDto(String kind, String title, String description, String category,
                                   Integer offsetDays, Boolean active) {
        this(kind, title, description, category, offsetDays, active,
                null, null, null, null, null, null, null);
    }
}
