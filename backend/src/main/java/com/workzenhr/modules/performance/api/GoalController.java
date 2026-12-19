package com.workzenhr.modules.performance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.performance.application.GoalActorContext;
import com.workzenhr.modules.performance.application.GoalCreateRequestDTO;
import com.workzenhr.modules.performance.application.GoalEnvelopeDTO;
import com.workzenhr.modules.performance.application.GoalListQueryDTO;
import com.workzenhr.modules.performance.application.GoalListResponseDTO;
import com.workzenhr.modules.performance.application.GoalPatchRequestDTO;
import com.workzenhr.modules.performance.application.GoalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Port of api/performance/goals/route.ts (GET list, POST create) and
 * api/performance/goals/[id]/route.ts (PATCH update).
 *
 * <p>Actor context (Wave X): built exclusively from the authenticated
 * tenant session via {@link CurrentUserProvider} — tenant id, email, role,
 * linked employee id and resolved permissions all come from the login,
 * never from a request header/body. The TS feature gate and maintenance
 * gate stay with the foundation layer (documented in
 * docs/modules/performance.md); scope/ownership permission rules live in
 * {@link GoalService} as in TS.
 */
@RestController
@RequestMapping("/api/v1/tenant/performance/goals")
@Validated
public class GoalController {

    private final GoalService goalService;
    private final CurrentUserProvider currentUserProvider;

    public GoalController(GoalService goalService, CurrentUserProvider currentUserProvider) {
        this.goalService = goalService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<GoalListResponseDTO> listGoals(
            @RequestParam(defaultValue = "mine") @Pattern(regexp = "mine|all") String scope,
            @RequestParam(required = false) @Pattern(regexp = "^Q[1-4] \\d{4}$",
                    message = "quarter must look like 'Q1 2026'") String quarter,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int pageSize) {
        GoalActorContext ctx = actorContext();
        GoalListQueryDTO query = new GoalListQueryDTO(scope, quarter, page, pageSize);
        return ApiResponse.ok(goalService.listGoals(ctx, query));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<GoalEnvelopeDTO> createGoal(@Valid @RequestBody GoalCreateRequestDTO body) {
        return ApiResponse.ok(new GoalEnvelopeDTO(goalService.createGoal(actorContext(), body)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<GoalEnvelopeDTO> patchGoal(@PathVariable String id,
                                                  @Valid @RequestBody GoalPatchRequestDTO body) {
        return ApiResponse.ok(new GoalEnvelopeDTO(goalService.patchGoal(actorContext(), id, body)));
    }

    /** Company → department → individual alignment cascade with weights. */
    @GetMapping("/tree")
    public ApiResponse<List<com.workzenhr.modules.performance.application.GoalNodeDTO>> goalTree(
            @RequestParam(required = false) @Pattern(regexp = "^Q[1-4] \\d{4}$",
                    message = "quarter must look like 'Q1 2026'") String quarter) {
        return ApiResponse.ok(goalService.goalTree(actorContext(), quarter));
    }

    private GoalActorContext actorContext() {
        CurrentUser user = currentUserProvider.requireTenantUser();
        return new GoalActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.employeeId(),
                user.permissions() == null ? List.of() : List.copyOf(user.permissions()));
    }
}
