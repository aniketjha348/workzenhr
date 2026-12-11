package com.workzenhr.modules.billing.api;

import com.workzenhr.modules.billing.application.PlanService;
import com.workzenhr.modules.billing.application.PublicPlanListResponseDTO;
import com.workzenhr.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public plans catalog. TS source: {@code src/app/api/v1/public/plans}
 * (stub to {@code modules/billing/api/public-plans/route.ts}); no auth gate.
 * Also consumed by the marketing pricing section and the signup flow.
 */
@RestController
@RequestMapping("/api/v1/public/plans")
public class PublicPlanController {

    private final PlanService planService;

    public PublicPlanController(PlanService planService) {
        this.planService = planService;
    }

    @GetMapping
    public ApiResponse<PublicPlanListResponseDTO> listPublicPlans() {
        return ApiResponse.ok(planService.listPublicPlans());
    }
}
