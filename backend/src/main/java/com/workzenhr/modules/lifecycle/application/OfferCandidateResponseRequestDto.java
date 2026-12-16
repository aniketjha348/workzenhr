package com.workzenhr.modules.lifecycle.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * HR-side recording of a candidate's accept/decline (the public token
 * endpoint is OUT of scope; {@code response_token_hash} is reserved for it).
 * Only a live SENT offer can be responded to.
 */
public record OfferCandidateResponseRequestDto(
        @NotBlank @Pattern(regexp = "ACCEPT|DECLINE") String action,
        @Size(max = 1000) String note) {
}
