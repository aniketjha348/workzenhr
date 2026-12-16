package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.lifecycle.application.OfferCandidateResponseRequestDto;
import com.workzenhr.modules.lifecycle.application.OfferServiceImpl;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/public/offers — candidate-facing offer view + response (B10).
 * Unauthenticated by design (anyRequest permitAll + the generic
 * {@code PublicEndpointRateLimitFilter} throttle for /api/v1/public/**):
 * possession of the raw response token (minted once by the HR send flow,
 * hash-only at rest) in the {@code X-Offer-Token} header is the credential.
 */
@RestController
@RequestMapping("/api/v1/public/offers")
public class PublicOfferController {

    private final OfferServiceImpl offerService;

    public PublicOfferController(OfferServiceImpl offerService) {
        this.offerService = offerService;
    }

    /** GET /{id} — minimal token-verified offer view (no internal ids/refs). */
    @GetMapping("/{id}")
    public ApiResponse<OfferServiceImpl.PublicOfferView> viewOffer(
            @PathVariable String id,
            @RequestHeader(value = "X-Offer-Token", required = false) String token) {
        return ApiResponse.ok(offerService.viewPublicOffer(id, token));
    }

    /** POST /{id}/respond — accept/decline via the shared HR/public response core. */
    @PostMapping("/{id}/respond")
    public ApiResponse<OfferServiceImpl.PublicOfferView> respond(
            @PathVariable String id,
            @RequestHeader(value = "X-Offer-Token", required = false) String token,
            @Valid @RequestBody OfferCandidateResponseRequestDto body) {
        return ApiResponse.ok(offerService.recordPublicResponse(id, token, body));
    }
}
