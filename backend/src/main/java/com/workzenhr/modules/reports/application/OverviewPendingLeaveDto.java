package com.workzenhr.modules.reports.application;

/**
 * Local projection of the leave module's {@code LeaveRequestDTO}
 * ({@code D:\hrms\src\modules\leave\types.ts}) for the overview pending-leave
 * card (latest 6). TODO: replace with the leave module's read contract once it
 * exists — never import it here (hard rule); keep fields identical to the TS DTO.
 */
public record OverviewPendingLeaveDto(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String leaveTypeId,
        String leaveTypeName,
        String colorKey,
        String startDate,
        String endDate,
        double days,
        String reason,
        String status,
        String reviewerEmail,
        String reviewNote,
        String reviewedAt,
        String createdAt) {
}
