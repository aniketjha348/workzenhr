package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.OfferCandidateResponseRequestDto;
import com.workzenhr.modules.lifecycle.application.OfferCreateRequestDto;
import com.workzenhr.modules.lifecycle.application.OfferListResponseDto;
import com.workzenhr.modules.lifecycle.application.OfferRegenerateRequestDto;
import com.workzenhr.modules.lifecycle.application.OfferResponseDto;
import com.workzenhr.modules.lifecycle.application.OfferSendRequestDto;
import com.workzenhr.modules.lifecycle.application.OfferService;
import com.workzenhr.modules.lifecycle.application.OfferWithdrawRequestDto;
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
 * /api/v1/tenant/lifecycle/offers — offer register + create/send/respond/
 * withdraw/regenerate (perm lifecycle:manage). Candidate responses are
 * HR-recorded here; the public token endpoint is a future integration point.
 */
@RestController
@RequestMapping("/api/v1/tenant/lifecycle/offers")
public class OfferController {

    private final OfferService offerService;
    private final CurrentUserProvider currentUserProvider;

    public OfferController(OfferService offerService, CurrentUserProvider currentUserProvider) {
        this.offerService = offerService;
        this.currentUserProvider = currentUserProvider;
    }

    private LifecycleActorContext ctx() {
        CurrentUser actor = currentUserProvider.requireTenantUser("lifecycle:manage");
        return new LifecycleActorContext(actor.tenantId(), actor.email(), actor.role());
    }

    @GetMapping
    public ApiResponse<OfferListResponseDto> listOffers() {
        return ApiResponse.ok(offerService.listOffers(ctx()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OfferResponseDto> createOffer(@Valid @RequestBody OfferCreateRequestDto body) {
        return ApiResponse.ok(offerService.createOffer(ctx(), body));
    }

    @GetMapping("/{id}")
    public ApiResponse<OfferResponseDto> getOffer(@PathVariable String id) {
        return ApiResponse.ok(offerService.getOffer(ctx(), id));
    }

    @PostMapping("/{id}/send")
    public ApiResponse<OfferResponseDto> sendOffer(@PathVariable String id,
                                                    @Valid @RequestBody(required = false) OfferSendRequestDto body) {
        return ApiResponse.ok(offerService.sendOffer(ctx(), id, body));
    }

    @PostMapping("/{id}/response")
    public ApiResponse<OfferResponseDto> recordResponse(@PathVariable String id,
                                                          @Valid @RequestBody OfferCandidateResponseRequestDto body) {
        return ApiResponse.ok(offerService.recordResponse(ctx(), id, body));
    }

    @PostMapping("/{id}/withdraw")
    public ApiResponse<OfferResponseDto> withdrawOffer(@PathVariable String id,
                                                         @Valid @RequestBody(required = false) OfferWithdrawRequestDto body) {
        return ApiResponse.ok(offerService.withdrawOffer(ctx(), id, body));
    }

    @PostMapping("/{id}/regenerate")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<OfferResponseDto> regenerateOffer(@PathVariable String id,
                                                           @Valid @RequestBody(required = false) OfferRegenerateRequestDto body) {
        return ApiResponse.ok(offerService.regenerateOffer(ctx(), id, body));
    }
}
