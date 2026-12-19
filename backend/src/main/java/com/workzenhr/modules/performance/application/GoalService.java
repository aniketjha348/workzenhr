package com.workzenhr.modules.performance.application;

import java.util.List;

/**
 * Port of the goal operations in services/goal.service.server.ts
 * ({@code listGoals}/{@code createGoal}/{@code patchGoal}): scope permission,
 * assignee ownership, progress always derived from current/target, status
 * follows progress (auto-complete / reopen-on-drop), tenant audits.
 *
 * <p>{@link #goalTree} is the issue #113 alignment cascade: goals linked by
 * {@code parentGoalId} rendered company → department → individual with
 * per-goal weights.
 */
public interface GoalService {

    GoalListResponseDTO listGoals(GoalActorContext ctx, GoalListQueryDTO query);

    GoalDTO createGoal(GoalActorContext ctx, GoalCreateRequestDTO body);

    GoalDTO patchGoal(GoalActorContext ctx, String id, GoalPatchRequestDTO body);

    List<GoalNodeDTO> goalTree(GoalActorContext ctx, String quarter);
}
