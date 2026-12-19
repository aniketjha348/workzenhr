package com.workzenhr.modules.performance.application;

import java.util.List;

/** Cycle detail: dashboard row + visible participant rows + advance state. */
public record ReviewCycleDetailDTO(
        ReviewCycleDTO cycle,
        List<CycleParticipantDTO> participants,
        CycleActionStateDTO actions
) {
}
