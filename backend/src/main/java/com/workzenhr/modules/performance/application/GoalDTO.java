package com.workzenhr.modules.performance.application;

/** Port of {@code GoalDTO} in {@code types.ts}. */
public record GoalDTO(
        String id,
        String employeeId,
        String employeeName,
        String title,
        String description,
        String metric,
        Double targetValue,
        Double currentValue,
        String unit,
        Integer progress,
        String status,
        String quarter,
        String dueDate,
        String parentGoalId,
        Integer weight,
        String alignmentLevel
) {
}
