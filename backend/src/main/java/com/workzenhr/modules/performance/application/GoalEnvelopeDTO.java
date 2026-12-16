package com.workzenhr.modules.performance.application;

/** TS POST/PATCH /performance/goals responses wrap the goal as {@code { goal }}. */
public record GoalEnvelopeDTO(
        GoalDTO goal
) {
}
