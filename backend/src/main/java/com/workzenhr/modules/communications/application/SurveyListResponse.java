package com.workzenhr.modules.communications.application;

import java.util.List;

/** GET /surveys payload. */
public record SurveyListResponse(List<SurveyDTO> surveys) {

    public SurveyListResponse {
        surveys = surveys == null ? List.of() : List.copyOf(surveys);
    }
}
