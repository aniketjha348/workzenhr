package com.workzenhr.modules.performance.application;

/**
 * Port of the goal operations in services/goal.service.server.ts
 * ({@code listGoals}/{@code createGoal}/{@code patchGoal}): scope permission,
 * assignee ownership, progress always derived from current/target, status
 * follows progress (auto-complete / reopen-on-drop), tenant audits.
 */
public interface GoalService {

    GoalListResponseDTO listGoals(GoalActorContext ctx, GoalListQueryDTO query);

    GoalDTO createGoal(GoalActorContext ctx, GoalCreateRequestDTO body);

    GoalDTO patchGoal(GoalActorContext ctx, String id, GoalPatchRequestDTO body);
}
