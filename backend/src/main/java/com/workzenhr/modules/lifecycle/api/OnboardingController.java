package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.OnboardingChecklistDto;
import com.workzenhr.modules.lifecycle.application.OnboardingContext;
import com.workzenhr.modules.lifecycle.application.OnboardingService;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/v1/tenant/onboarding — OWNER setup checklist.
 * Port of {@code src/app/api/v1/tenant/onboarding/route.ts} -&gt;
 * {@code modules/lifecycle/api/onboarding/route.ts} (GET only).
 *
 * <p>The tenant, actor role, industry and about come from the session and the
 * server-side tenant profile (no headers); the OWNER gate is enforced by the
 * service impl via {@code actorRole} (TS throws 403 in the route).
 */
@RestController
@RequestMapping("/api/v1/tenant/onboarding")
public class OnboardingController {

    private final OnboardingService onboardingService;
    private final CurrentUserProvider currentUserProvider;
    private final TenantProfilePort tenantProfilePort;

    public OnboardingController(OnboardingService onboardingService,
                                CurrentUserProvider currentUserProvider,
                                TenantProfilePort tenantProfilePort) {
        this.onboardingService = onboardingService;
        this.currentUserProvider = currentUserProvider;
        this.tenantProfilePort = tenantProfilePort;
    }

    @GetMapping
    public ApiResponse<OnboardingChecklistDto> getOnboardingChecklist() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        TenantProfile profile = tenantProfilePort.findById(actor.tenantId()).orElse(null);
        return ApiResponse.ok(onboardingService.getOnboardingChecklist(new OnboardingContext(
                actor.tenantId(),
                profile == null ? null : profile.industry(),
                profile == null ? null : profile.about(),
                actor.role())));
    }
}
