package com.workzenhr.modules.lifecycle.application;

/**
 * Preboarding (V14): invite (token minted, hash stored, raw shown once) -&gt;
 * submit/resubmit -&gt; HR field reviews -&gt; verify -&gt; convert to employee via
 * {@code PreboardingHirePort} (employees-owned adapter = integration point;
 * honest 503 until it registers, CandidateHirePort precedent). All endpoints
 * are authenticated {@code lifecycle:manage}; the public candidate submit
 * endpoint is a future frontend integration point (hash check helper exists).
 */
public interface PreboardingService {

    PreboardingListResponseDto listPreboarding(LifecycleActorContext ctx);

    PreboardingDetailResponseDto getPreboarding(LifecycleActorContext ctx, String id);

    /** POST /lifecycle/preboarding/invite (201) — raw token returned once. */
    PreboardingInviteResponseDto invite(LifecycleActorContext ctx, PreboardingInviteRequestDto body);

    /** POST /lifecycle/preboarding/{id}/reinvite — rotate token + expiry. */
    PreboardingInviteResponseDto reinvite(LifecycleActorContext ctx, String id);

    /** POST /lifecycle/preboarding/{id}/submit — record submission/resubmission. */
    PreboardingResponseDto submit(LifecycleActorContext ctx, String id, PreboardingSubmitRequestDto body);

    /** POST /lifecycle/preboarding/{id}/flag-field — HR correction request. */
    FieldReviewResponseDto flagField(LifecycleActorContext ctx, String id, PreboardingFlagFieldRequestDto body);

    /** POST /lifecycle/preboarding/reviews/{reviewId}/resolve. */
    FieldReviewResponseDto resolveReview(LifecycleActorContext ctx, String reviewId,
                                         PreboardingResolveReviewRequestDto body);

    /** POST /lifecycle/preboarding/{id}/verify — requires SUBMITTED + no OPEN reviews. */
    PreboardingResponseDto verify(LifecycleActorContext ctx, String id);

    /** POST /lifecycle/preboarding/{id}/convert — VERIFIED -&gt; employee via hire port. */
    PreboardingResponseDto convert(LifecycleActorContext ctx, String id);
}
