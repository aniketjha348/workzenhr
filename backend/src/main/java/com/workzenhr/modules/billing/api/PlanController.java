package com.workzenhr.modules.billing.api;

import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.billing.application.PlanCreateRequest;
import com.workzenhr.modules.billing.application.PlanDTO;
import com.workzenhr.modules.billing.application.PlanListResponseDTO;
import com.workzenhr.modules.billing.application.PlanPatchRequest;
import com.workzenhr.modules.billing.application.PlanService;
import com.workzenhr.modules.billing.application.SinglePlanResponseDTO;
import com.workzenhr.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Platform plan catalog. TS source: {@code src/app/api/v1/platform/plans}
 * (stubs to {@code modules/billing/api/plans}); role gates are
 * SUPPORT (list) / SUPER_ADMIN (create, patch), now enforced via
 * {@link CurrentUserProvider#requirePlatformUser(String)} at the start of
 * every handler (audit H-1).
 */
@RestController
@RequestMapping("/api/v1/platform/plans")
public class PlanController {

    private final PlanService planService;
    private final CurrentUserProvider currentUserProvider;

    public PlanController(PlanService planService, CurrentUserProvider currentUserProvider) {
        this.planService = planService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<PlanListResponseDTO> listPlans() {
        currentUserProvider.requirePlatformUser("SUPPORT");
        return ApiResponse.ok(planService.listPlans());
    }

    @PostMapping
    public ApiResponse<SinglePlanResponseDTO> createPlan(@Valid @RequestBody PlanCreateRequest request) {
        currentUserProvider.requirePlatformUser("SUPER_ADMIN");
        PlanDTO plan = planService.createPlan(request);
        return ApiResponse.ok(new SinglePlanResponseDTO(plan));
    }

    @PatchMapping("/{id}")
    public ApiResponse<SinglePlanResponseDTO> patchPlan(@PathVariable String id,
                                                        @Valid @RequestBody PlanPatchRequest request) {
        currentUserProvider.requirePlatformUser("SUPER_ADMIN");
        PlanDTO plan = planService.patchPlan(id, request);
        return ApiResponse.ok(new SinglePlanResponseDTO(plan));
    }
}
