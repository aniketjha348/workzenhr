package com.workzenhr.modules.recruitment.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.recruitment.application.AnalyticsActorContext;
import com.workzenhr.modules.recruitment.application.RecruitmentAnalyticsDTO;
import com.workzenhr.modules.recruitment.application.RecruitmentAnalyticsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/v1/tenant/recruitment/analytics} — port of {@code api/recruitment/analytics/route.ts}.
 * The tenant comes from the authenticated session; the read requires
 * {@code recruitment:read}.
 */
@RestController
@RequestMapping("/api/v1/tenant/recruitment/analytics")
public class RecruitmentAnalyticsController {

    private final RecruitmentAnalyticsService analyticsService;
    private final CurrentUserProvider currentUserProvider;

    public RecruitmentAnalyticsController(RecruitmentAnalyticsService analyticsService,
                                          CurrentUserProvider currentUserProvider) {
        this.analyticsService = analyticsService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET — hiring funnel, pipeline health and time-to-hire for the actor's tenant. */
    @GetMapping
    public ApiResponse<RecruitmentAnalyticsDTO> getAnalytics() {
        CurrentUser actor = currentUserProvider.requireTenantUser("recruitment:read");
        return ApiResponse.ok(analyticsService.getAnalytics(new AnalyticsActorContext(actor.tenantId())));
    }
}
