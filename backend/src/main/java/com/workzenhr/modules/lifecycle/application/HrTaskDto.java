package com.workzenhr.modules.lifecycle.application;

import java.time.Instant;

/**
 * Port of {@code HrTaskDTO} in {@code D:\hrms\src\modules\lifecycle\types.ts}.
 * employeeName/employeeCode are joined from the employees module at
 * service-impl time (not stored here). dueDate stays a YYYY-MM-DD string;
 * completedAt/createdAt are instants (ISO-8601 in JSON).
 *
 * <p>Additive V14 fields: {@code dependsOnTaskId} (completion gate),
 * {@code mandatory}, {@code remindBeforeDays} (worker reminder wiring is a
 * follow-up — the value is exposed here), {@code templateVersionNo}
 * (template version snapshot at generation) and
 * {@code completionOverrideReason} (audit of a gate override).</p>
 */
public record HrTaskDto(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String exitRecordId,
        String kind,
        String templateId,
        String title,
        String description,
        String category,
        String status,
        String dueDate,
        String assigneeEmail,
        String note,
        Instant completedAt,
        String completedBy,
        Instant createdAt,
        String dependsOnTaskId,
        Boolean mandatory,
        Integer remindBeforeDays,
        Integer templateVersionNo,
        String completionOverrideReason) {

    /** Legacy arity (pre-V14): new fields default null/false. */
    public HrTaskDto(String id, String employeeId, String employeeName, String employeeCode,
                     String exitRecordId, String kind, String templateId, String title,
                     String description, String category, String status, String dueDate,
                     String assigneeEmail, String note, Instant completedAt, String completedBy,
                     Instant createdAt) {
        this(id, employeeId, employeeName, employeeCode, exitRecordId, kind, templateId, title,
                description, category, status, dueDate, assigneeEmail, note, completedAt,
                completedBy, createdAt, null, Boolean.FALSE, null, null, null);
    }
}
