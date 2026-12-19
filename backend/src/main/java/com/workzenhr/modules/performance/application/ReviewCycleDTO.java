package com.workzenhr.modules.performance.application;

/**
 * Dashboard row for one review cycle (issue #113): period, template,
 * participant/completion counts, current stage and the caller's place in it.
 *
 * <p>{@code myStage} is the stage the caller can act in right now (for HR it
 * equals the cycle stage); {@code myRole} is {@code HR}, {@code REVIEWER},
 * {@code EMPLOYEE}, {@code RATER} or null when the cycle is only visible via a
 * read-all grant.
 */
public record ReviewCycleDTO(
        String id,
        String name,
        String templateId,
        String templateName,
        String periodStart,
        String periodEnd,
        String stage,
        String status,
        int participants,
        int selfDone,
        int managerDone,
        int calibrated,
        int shared,
        int acknowledged,
        int completionPct,
        String myStage,
        String myRole,
        String selfDueDate,
        String managerDueDate,
        String calibrationDueDate,
        String shareDueDate,
        String acknowledgeDueDate,
        String createdAt
) {
}
