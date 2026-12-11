package com.workzenhr.modules.lifecycle.application;

/**
 * Port of {@code HrTaskTemplateDTO} in {@code D:\hrms\src\modules\lifecycle\types.ts}.
 * Additive V14 fields: {@code versionNo} (bumped on substantive patch, frozen
 * onto generated tasks), scoping ({@code departmentId/designationId/locationId/
 * employmentType}, null = tenant-wide), {@code mandatory},
 * {@code remindBeforeDays} and {@code dependsOnTemplateId}.
 */
public record HrTaskTemplateDto(
        String id,
        String kind,
        String title,
        String description,
        String category,
        Integer offsetDays,
        Boolean active,
        Integer versionNo,
        String departmentId,
        String designationId,
        String locationId,
        String employmentType,
        Boolean mandatory,
        Integer remindBeforeDays,
        String dependsOnTemplateId) {

    /** Legacy arity (pre-V14). */
    public HrTaskTemplateDto(String id, String kind, String title, String description,
                             String category, Integer offsetDays, Boolean active) {
        this(id, kind, title, description, category, offsetDays, active,
                1, null, null, null, null, Boolean.FALSE, null, null);
    }
}
