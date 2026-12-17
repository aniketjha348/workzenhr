package com.workzenhr.modules.attendance.application;

import com.workzenhr.modules.attendance.domain.WfhStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** One Work From Home request row. */
public record WfhRequestDTO(
        String id,
        String tenantId,
        String employeeId,
        String employeeName,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal days,
        boolean halfDay,
        String reason,
        WfhStatus status,
        String approverEmail,
        String reviewNote,
        LocalDateTime decidedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
