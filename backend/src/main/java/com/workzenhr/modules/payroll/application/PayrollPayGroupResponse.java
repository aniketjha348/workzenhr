package com.workzenhr.modules.payroll.application;

import java.time.LocalDateTime;

/** Pay-group summary (Wave R1). */
public record PayrollPayGroupResponse(String id, String name, String criteriaType,
                                      String criteriaValue, Boolean isActive,
                                      LocalDateTime createdAt, LocalDateTime updatedAt) {
}
