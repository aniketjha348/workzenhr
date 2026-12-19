package com.workzenhr.modules.performance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.performance.application.CalibrationViewDTO;
import com.workzenhr.modules.performance.application.CycleParticipantInputDTO;
import com.workzenhr.modules.performance.application.CycleStageSubmitRequestDTO;
import com.workzenhr.modules.performance.application.ForcedDistributionRequestDTO;
import com.workzenhr.modules.performance.application.ForcedDistributionSuggestionDTO;
import com.workzenhr.modules.performance.application.HikeRecommendationDTO;
import com.workzenhr.modules.performance.application.ReviewActorContext;
import com.workzenhr.modules.performance.application.ReviewCycleCreateRequestDTO;
import com.workzenhr.modules.performance.application.ReviewCycleDTO;
import com.workzenhr.modules.performance.application.ReviewCycleDetailDTO;
import com.workzenhr.modules.performance.application.ReviewCycleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Review cycle engine API (issue #113): dashboard, cycle detail, stage
 * advance, stage-locked wizard actions, calibration/9-box, forced
 * distribution preview and hike recommendations.
 *
 * <p>Every rule (HR-only calibration, participant masking, stage locks) lives
 * in {@link ReviewCycleService}; the controller only builds the actor context
 * from the authenticated session.
 */
@RestController
@RequestMapping("/api/v1/tenant/performance/cycles")
@Validated
public class ReviewCycleController {

    private final ReviewCycleService cycleService;
    private final CurrentUserProvider currentUserProvider;

    public ReviewCycleController(ReviewCycleService cycleService, CurrentUserProvider currentUserProvider) {
        this.cycleService = cycleService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<ReviewCycleDTO>> listCycles() {
        return ApiResponse.ok(cycleService.listCycles(actorContext()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReviewCycleDetailDTO> createCycle(
            @Valid @RequestBody ReviewCycleCreateRequestDTO body) {
        return ApiResponse.ok(cycleService.createCycle(actorContext(), body));
    }

    @GetMapping("/{id}")
    public ApiResponse<ReviewCycleDetailDTO> getCycle(@PathVariable String id) {
        return ApiResponse.ok(cycleService.getCycle(actorContext(), id));
    }

    @PostMapping("/{id}/participants")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReviewCycleDetailDTO> addParticipant(
            @PathVariable String id,
            @Valid @RequestBody CycleParticipantInputDTO body) {
        return ApiResponse.ok(cycleService.addParticipant(actorContext(), id, body));
    }

    /** Moves the cycle to its next stage when the current stage is complete. */
    @PostMapping("/{id}/advance")
    public ApiResponse<ReviewCycleDetailDTO> advanceCycle(@PathVariable String id) {
        return ApiResponse.ok(cycleService.advanceCycle(actorContext(), id));
    }

    /** Stage-locked wizard action (submit_self / submit_manager / calibrate / share / acknowledge). */
    @PatchMapping("/{id}/stage")
    public ApiResponse<ReviewCycleDetailDTO> submitStage(
            @PathVariable String id,
            @Valid @RequestBody CycleStageSubmitRequestDTO body) {
        return ApiResponse.ok(cycleService.submitStage(actorContext(), id, body));
    }

    @GetMapping("/{id}/calibration")
    public ApiResponse<CalibrationViewDTO> getCalibration(@PathVariable String id) {
        return ApiResponse.ok(cycleService.getCalibration(actorContext(), id));
    }

    @PostMapping("/{id}/calibration/preview")
    public ApiResponse<ForcedDistributionSuggestionDTO> previewForcedDistribution(
            @PathVariable String id,
            @Valid @RequestBody ForcedDistributionRequestDTO body) {
        return ApiResponse.ok(cycleService.previewForcedDistribution(actorContext(), id, body));
    }

    @GetMapping("/{id}/hike-recommendations")
    public ApiResponse<List<HikeRecommendationDTO>> hikeRecommendations(@PathVariable String id) {
        return ApiResponse.ok(cycleService.hikeRecommendations(actorContext(), id));
    }

    private ReviewActorContext actorContext() {
        CurrentUser user = currentUserProvider.requireTenantUser();
        return new ReviewActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : List.copyOf(user.permissions()));
    }
}
