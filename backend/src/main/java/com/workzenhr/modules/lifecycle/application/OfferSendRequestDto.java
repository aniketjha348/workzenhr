package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;

/**
 * Send a DRAFT offer. Expiry resolution: explicit {@code expiresAt} wins,
 * else {@code validityDays} from now (default 14), else a future expiry
 * already stored on the draft.
 */
public record OfferSendRequestDto(Instant expiresAt, @Min(1) @Max(90) Integer validityDays) {
}
