package com.workzenhr.modules.communications.application;

/**
 * Results of one survey. When {@code suppressed} is true the response count is
 * below the anonymity threshold and every breakdown field is null/empty - only
 * {@code responseCount} and {@code anonymityThreshold} are returned.
 */
public record SurveyResultsResponse(
        String surveyId,
        String title,
        String kind,
        String status,
        long responseCount,
        int anonymityThreshold,
        boolean suppressed,
        Integer eNpsScore,
        Long promoters,
        Long passives,
        Long detractors,
        Double promoterPercent,
        Double detractorPercent,
        java.util.List<NpsBucketDTO> distribution,
        java.util.List<SurveyQuestionResultDTO> questions) {

    public SurveyResultsResponse {
        distribution = distribution == null ? java.util.List.of() : java.util.List.copyOf(distribution);
        questions = questions == null ? java.util.List.of() : java.util.List.copyOf(questions);
    }
}
