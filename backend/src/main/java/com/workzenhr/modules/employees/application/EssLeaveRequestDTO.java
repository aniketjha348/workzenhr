package com.workzenhr.modules.employees.application;

import java.math.BigDecimal;

/** Employees-local summary of the leave-owned LeaveRequestDTO (latest 5 for self). */
public record EssLeaveRequestDTO(
        String id,
        String employeeId,
        String employeeName,
        String employeeCode,
        String leaveTypeId,
        String leaveTypeName,
        String colorKey,
        String startDate,
        String endDate,
        BigDecimal days,
        String reason,
        String status,
        String reviewerEmail,
        String reviewNote,
        String reviewedAt,
        String createdAt) {
}
