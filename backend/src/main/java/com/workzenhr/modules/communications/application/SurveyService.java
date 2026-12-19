package com.workzenhr.modules.communications.application;

/**
 * Structured engagement surveys (eNPS / pulse) - the survey surface added by
 * issue #117 while polls stay lightweight.
 *
 * <p>Rules: any member with {@code surveys:respond} sees open surveys and may
 * submit exactly one response; {@code surveys:manage} holders create, close,
 * reopen, delete and read results. Results are aggregates only - respondent
 * identities are never returned - and a breakdown is suppressed until an
 * anonymous survey reaches its anonymity threshold.
 */
public interface SurveyService {

    /** GET /surveys - tenant surveys with participation state. */
    SurveyListResponse listSurveys(SurveyActorContext ctx);

    /** POST /surveys - create a survey (and the standard eNPS question when none is supplied). */
    SurveyDetailResponse createSurvey(SurveyActorContext ctx, CreateSurveyRequest request);

    /** GET /surveys/{id} - one survey with questions. */
    SurveyDetailResponse getSurvey(SurveyActorContext ctx, String id);

    /** GET /surveys/{id}/results - anonymity-thresholded aggregates (surveys:manage). */
    SurveyResultsResponse results(SurveyActorContext ctx, String id);

    /** POST /surveys/{id}/responses - submit the caller's one response. */
    SurveyDetailResponse submitResponse(SurveyActorContext ctx, String id, SubmitSurveyResponseRequest request);

    /** PATCH /surveys/{id} - { action: close|reopen } (surveys:manage). */
    SurveyDetailResponse patchSurvey(SurveyActorContext ctx, String id, PatchSurveyRequest request);

    /** DELETE /surveys/{id} - soft delete (surveys:manage). */
    DeleteResponse deleteSurvey(SurveyActorContext ctx, String id);
}
