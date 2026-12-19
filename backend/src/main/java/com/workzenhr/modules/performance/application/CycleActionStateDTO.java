package com.workzenhr.modules.performance.application;

/**
 * Cycle-level action state for the detail view (issue #113): whether the
 * caller may advance the stage, what the next stage is and why it is blocked.
 */
public record CycleActionStateDTO(
        boolean canManage,
        boolean canAdvance,
        String stage,
        String nextStage,
        String advanceBlockedReason
) {
}
