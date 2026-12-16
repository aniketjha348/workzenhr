package com.workzenhr.modules.lifecycle.application;

/**
 * Offer management (V14): create-from-template (snapshot frozen, documents
 * rendering NOT faked), send, HR-recorded candidate response, lazy expiry,
 * withdraw and regenerate. Public candidate-token endpoints and the e-sign
 * provider adapter are integration points (hash column + esignStatus field
 * reserved); every endpoint here is authenticated {@code lifecycle:manage}.
 */
public interface OfferService {

    OfferListResponseDto listOffers(LifecycleActorContext ctx);

    OfferResponseDto getOffer(LifecycleActorContext ctx, String id);

    /** POST /lifecycle/offers (201) — DRAFT offer with template snapshot. */
    OfferResponseDto createOffer(LifecycleActorContext ctx, OfferCreateRequestDto body);

    /** POST /lifecycle/offers/{id}/send — DRAFT -&gt; SENT with expiry. */
    OfferResponseDto sendOffer(LifecycleActorContext ctx, String id, OfferSendRequestDto body);

    /** POST /lifecycle/offers/{id}/response — SENT -&gt; ACCEPTED/DECLINED (HR-recorded). */
    OfferResponseDto recordResponse(LifecycleActorContext ctx, String id, OfferCandidateResponseRequestDto body);

    /** POST /lifecycle/offers/{id}/withdraw — DRAFT/SENT -&gt; WITHDRAWN. */
    OfferResponseDto withdrawOffer(LifecycleActorContext ctx, String id, OfferWithdrawRequestDto body);

    /** POST /lifecycle/offers/{id}/regenerate — new DRAFT linked supersedesId -&gt; source. */
    OfferResponseDto regenerateOffer(LifecycleActorContext ctx, String id, OfferRegenerateRequestDto body);
}
