package com.workzenhr.modules.lifecycle.application;

/**
 * Invite/re-invite response: {@code inviteToken} is the RAW token shown
 * exactly once (plaintext-once semantics, email-verification precedent) —
 * only its SHA-256 hash is persisted, so it cannot be recovered later.
 * No mail sender is wired yet; HR delivers it out-of-band.
 */
public record PreboardingInviteResponseDto(PreboardingDto record, String inviteToken) {
}
