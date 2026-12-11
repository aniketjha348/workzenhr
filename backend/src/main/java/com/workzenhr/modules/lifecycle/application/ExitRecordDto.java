package com.workzenhr.modules.lifecycle.application;

import java.time.Instant;

/**
 * Port of {@code ExitRecordDTO} in {@code D:\hrms\src\modules\lifecycle\types.ts}.
 * employeeName/employeeCode/designationTitle/departmentName/joiningDate are
 * joined from the employees module at service-impl time.
 * V14 additive: {@code flowId} (the ExitFlowConfig that seeded the checklist,
 * null for the generic template checklist).
 */
public record ExitRecordDto(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String designationTitle,
        String departmentName,
        String joiningDate,
        String type,
        String reason,
        String noticeDate,
        String lastWorkingDate,
        String status,
        ExitSettlementDto settlement,
        String initiatedBy,
        Instant initiatedAt,
        Instant settledAt,
        String settledBy,
        String notes,
        ExitTaskCountsDto taskCounts,
        String flowId) {

    /** Legacy arity (pre-V14). */
    public ExitRecordDto(String id, String employeeId, String employeeName, String employeeCode,
                         String designationTitle, String departmentName, String joiningDate,
                         String type, String reason, String noticeDate, String lastWorkingDate,
                         String status, ExitSettlementDto settlement, String initiatedBy,
                         Instant initiatedAt, Instant settledAt, String settledBy, String notes,
                         ExitTaskCountsDto taskCounts) {
        this(id, employeeId, employeeName, employeeCode, designationTitle, departmentName, joiningDate,
                type, reason, noticeDate, lastWorkingDate, status, settlement, initiatedBy, initiatedAt,
                settledAt, settledBy, notes, taskCounts, null);
    }
}
