package com.workzenhr.modules.communications.application;

import java.util.List;

/** TS listPolls return shape: {@code { polls }}. */
public record PollListResponse(
        List<PollDTO> polls) {
}
