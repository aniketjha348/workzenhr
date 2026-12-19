package com.workzenhr.modules.performance.application;

import java.util.List;

/** One node of the goal alignment tree (company → department → individual). */
public record GoalNodeDTO(
        GoalDTO goal,
        List<GoalNodeDTO> children
) {
}
