package com.workzenhr.modules.communications.application;

/** How many respondents picked one choice option. */
public record SurveyOptionResultDTO(String optionId, String label, long count) {
}
