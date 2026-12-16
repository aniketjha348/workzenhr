package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.FieldReviewResponseDto;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.PreboardingDetailResponseDto;
import com.workzenhr.modules.lifecycle.application.PreboardingFlagFieldRequestDto;
import com.workzenhr.modules.lifecycle.application.PreboardingInviteRequestDto;
import com.workzenhr.modules.lifecycle.application.PreboardingInviteResponseDto;
import com.workzenhr.modules.lifecycle.application.PreboardingListResponseDto;
import com.workzenhr.modules.lifecycle.application.PreboardingResolveReviewRequestDto;
import com.workzenhr.modules.lifecycle.application.PreboardingResponseDto;
import com.workzenhr.modules.lifecycle.application.PreboardingService;
import com.workzenhr.modules.lifecycle.application.PreboardingSubmitRequestDto;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/lifecycle/preboarding — invite/submit/field-review/verify/
 * convert (perm lifecycle:manage). The raw invite token is returned only by
 * invite/reinvite, exactly once.
 */
@RestController
@RequestMapping("/api/v1/tenant/lifecycle/preboarding")
public class PreboardingController {

    private final PreboardingService preboardingService;
    private final CurrentUserProvider currentUserProvider;

    public PreboardingController(PreboardingService preboardingService,
                                 CurrentUserProvider currentUserProvider) {
        this.preboardingService = preboardingService;
        this.currentUserProvider = currentUserProvider;
    }

    private LifecycleActorContext ctx() {
        CurrentUser actor = currentUserProvider.requireTenantUser("lifecycle:manage");
        return new LifecycleActorContext(actor.tenantId(), actor.email(), actor.role());
    }

    @GetMapping
    public ApiResponse<PreboardingListResponseDto> listPreboarding() {
        return ApiResponse.ok(preboardingService.listPreboarding(ctx()));
    }

    @PostMapping("/invite")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PreboardingInviteResponseDto> invite(
            @Valid @RequestBody PreboardingInviteRequestDto body) {
        return ApiResponse.ok(preboardingService.invite(ctx(), body));
    }

    @GetMapping("/{id}")
    public ApiResponse<PreboardingDetailResponseDto> getPreboarding(@PathVariable String id) {
        return ApiResponse.ok(preboardingService.getPreboarding(ctx(), id));
    }

    @PostMapping("/{id}/reinvite")
    public ApiResponse<PreboardingInviteResponseDto> reinvite(@PathVariable String id) {
        return ApiResponse.ok(preboardingService.reinvite(ctx(), id));
    }

    @PostMapping("/{id}/submit")
    public ApiResponse<PreboardingResponseDto> submit(@PathVariable String id,
                                                        @Valid @RequestBody PreboardingSubmitRequestDto body) {
        return ApiResponse.ok(preboardingService.submit(ctx(), id, body));
    }

    @PostMapping("/{id}/flag-field")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FieldReviewResponseDto> flagField(@PathVariable String id,
                                                           @Valid @RequestBody PreboardingFlagFieldRequestDto body) {
        return ApiResponse.ok(preboardingService.flagField(ctx(), id, body));
    }

    @PostMapping("/reviews/{reviewId}/resolve")
    public ApiResponse<FieldReviewResponseDto> resolveReview(
            @PathVariable String reviewId,
            @Valid @RequestBody(required = false) PreboardingResolveReviewRequestDto body) {
        return ApiResponse.ok(preboardingService.resolveReview(ctx(), reviewId, body));
    }

    @PostMapping("/{id}/verify")
    public ApiResponse<PreboardingResponseDto> verify(@PathVariable String id) {
        return ApiResponse.ok(preboardingService.verify(ctx(), id));
    }

    @PostMapping("/{id}/convert")
    public ApiResponse<PreboardingResponseDto> convert(@PathVariable String id) {
        return ApiResponse.ok(preboardingService.convert(ctx(), id));
    }
}
