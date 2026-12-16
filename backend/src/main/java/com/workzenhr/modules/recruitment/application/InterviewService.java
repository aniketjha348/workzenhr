package com.workzenhr.modules.recruitment.application;

/**
 * Interview operations — port of {@code services/interview.service.server.ts} (interface only).
 * The implementation must preserve: no scheduling for HIRED/REJECTED candidates, outcome starts
 * {@code PENDING}, future-datetime validation of {@code scheduledAt}, the permission-holder
 * notification (excluding the scheduling actor) and outcome-change audits.
 *
 * <p>Cross-module TODO for the implementation: notifications
 * ({@code notifyPermissionHolders}, permission {@code recruitment:write}, kind {@code RECRUITMENT}).</p>
 */
public interface InterviewService {

    /**
     * GET interviews — {@code candidateId} nullable; {@code upcoming} restricts to
     * {@code scheduledAt >= now} and orders ascending (otherwise descending).
     */
    PagedResponse<InterviewDTO> listInterviews(
            InterviewActorContext ctx, String candidateId, boolean upcoming, int page, int pageSize);

    /** POST interviews — schedules a round for an active candidate. */
    InterviewDTO createInterview(InterviewActorContext ctx, InterviewCreateRequest body);

    /** PATCH interviews/{id} — feedback, rating and outcome. */
    InterviewDTO patchInterview(InterviewActorContext ctx, String id, InterviewPatchRequest body);
}
