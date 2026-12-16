package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.lifecycle.application.PreboardingServiceImpl;
import com.workzenhr.modules.lifecycle.application.PreboardingSubmitRequestDto;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/public/preboarding — candidate-facing preboarding view + submit
 * (B10). Unauthenticated by design (anyRequest permitAll + the generic
 * {@code PublicEndpointRateLimitFilter} throttle for /api/v1/public/**):
 * possession of the invite token (minted by invite/reinvite, hash-only at
 * rest) in the {@code X-Preboarding-Token} header is the credential —
 * a missing header answers 403, never an HR-recorded fallback.
 */
@RestController
@RequestMapping("/api/v1/public/preboarding")
public class PublicPreboardingController {

    private final PreboardingServiceImpl preboardingService;

    public PublicPreboardingController(PreboardingServiceImpl preboardingService) {
        this.preboardingService = preboardingService;
    }

    /** GET /{id} — minimal token-verified, masked view for form pre-fill. */
    @GetMapping("/{id}")
    public ApiResponse<PreboardingServiceImpl.PublicPreboardingView> viewPreboarding(
            @PathVariable String id,
            @RequestHeader(value = "X-Preboarding-Token", required = false) String token) {
        return ApiResponse.ok(preboardingService.viewPublicPreboarding(id, token));
    }

    /** POST /{id}/submit — candidate submission via the shared submit core. */
    @PostMapping("/{id}/submit")
    public ApiResponse<PreboardingServiceImpl.PublicPreboardingView> submit(
            @PathVariable String id,
            @RequestHeader(value = "X-Preboarding-Token", required = false) String token,
            @RequestBody(required = false) @Valid PreboardingSubmitRequestDto body) {
        return ApiResponse.ok(preboardingService.submitPublic(id, token, body));
    }
}
