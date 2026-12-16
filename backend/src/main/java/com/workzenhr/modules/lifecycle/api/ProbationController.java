package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.ProbationConfirmRequestDto;
import com.workzenhr.modules.lifecycle.application.ProbationConfirmResponseDto;
import com.workzenhr.modules.lifecycle.application.ProbationListResponseDto;
import com.workzenhr.modules.lifecycle.application.ProbationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/lifecycle/probation — GET list, POST confirm.
 * Port of {@code modules/lifecycle/api/lifecycle/probation/route.ts}
 * (perm {@code lifecycle:manage}, now enforced from the session).
 */
@RestController
@RequestMapping("/api/v1/tenant/lifecycle/probation")
public class ProbationController {

    private final ProbationService probationService;
    private final CurrentUserProvider currentUserProvider;

    public ProbationController(ProbationService probationService,
                               CurrentUserProvider currentUserProvider) {
        this.probationService = probationService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<ProbationListResponseDto> listProbation() {
        return ApiResponse.ok(probationService.listProbation(context()));
    }

    @PostMapping
    public ApiResponse<ProbationConfirmResponseDto> confirmProbation(
            @Valid @RequestBody ProbationConfirmRequestDto body) {
        return ApiResponse.ok(probationService.confirmProbation(context(), body));
    }

    private LifecycleActorContext context() {
        CurrentUser actor = currentUserProvider.requireTenantUser("lifecycle:manage");
        return new LifecycleActorContext(actor.tenantId(), actor.email(), actor.role());
    }
}
