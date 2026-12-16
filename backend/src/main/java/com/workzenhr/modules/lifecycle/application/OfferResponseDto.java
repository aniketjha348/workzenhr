package com.workzenhr.modules.lifecycle.application;

/**
 * Single-offer response wrapper (mirrors Task/Template/Exit response shapes).
 * {@code responseToken} carries the RAW candidate-response token and is set
 * ONLY by the send flow (plaintext-once semantics, invite-token precedent):
 * every other flow returns it {@code null} — only its SHA-256 hash is stored
 * ({@code response_token_hash}) and it is never re-exposed.
 */
public record OfferResponseDto(OfferDto offer, String responseToken) {

    /** Legacy construction: no raw token (all non-send flows). */
    public OfferResponseDto(OfferDto offer) {
        this(offer, null);
    }
}
