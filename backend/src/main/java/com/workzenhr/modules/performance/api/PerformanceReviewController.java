package com.workzenhr.modules.performance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.performance.application.PerformanceReviewCreateRequestDTO;
import com.workzenhr.modules.performance.application.PerformanceReviewEnvelopeDTO;
import com.workzenhr.modules.performance.application.PerformanceReviewListQueryDTO;
import com.workzenhr.modules.performance.application.PerformanceReviewListResponseDTO;
import com.workzenhr.modules.performance.application.PerformanceReviewPatchRequestDTO;
import com.workzenhr.modules.performance.application.PerformanceReviewService;
import com.workzenhr.modules.performance.application.ReviewActorContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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
 * Port of api/performance/reviews/route.ts (GET list, POST create) and
 * api/performance/reviews/[id]/route.ts (PATCH update).
 *
 * <p>Actor context (Wave X): built exclusively from the authenticated
 * tenant session via {@link CurrentUserProvider}. Create requires
 * {@code performance:manage_cycles} (TS route gate); list scope and patch
 * participant rules live in {@link PerformanceReviewService} as in TS. The
 * TS feature gate and maintenance gate stay with the foundation layer
 * (documented in docs/modules/performance.md).
 */
@RestController
@RequestMapping("/api/v1/tenant/performance/reviews")
@Validated
public class PerformanceReviewController {

    private static final String PERMISSION_MANAGE_CYCLES = "performance:manage_cycles";

    private final PerformanceReviewService reviewService;
    private final CurrentUserProvider currentUserProvider;

    public PerformanceReviewController(PerformanceReviewService reviewService,
                                       CurrentUserProvider currentUserProvider) {
        this.reviewService = reviewService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<PerformanceReviewListResponseDTO> listReviews(
            @RequestParam(defaultValue = "mine") @Pattern(regexp = "mine|pending|all") String scope,
            @RequestParam(required = false) @Size(max = 80) String cycle,
            @RequestParam(required = false) @Pattern(regexp = "DRAFT|IN_PROGRESS|SUBMITTED|ACKNOWLEDGED")
            String status,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int pageSize) {
        ReviewActorContext ctx = actorContext();
        PerformanceReviewListQueryDTO query =
                new PerformanceReviewListQueryDTO(scope, cycle, status, page, pageSize);
        return ApiResponse.ok(reviewService.listReviews(ctx, query));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PerformanceReviewEnvelopeDTO> createReview(
            @Valid @RequestBody PerformanceReviewCreateRequestDTO body) {
        // TS route gate: only cycle managers may open a review.
        ReviewActorContext ctx = actorContext(currentUserProvider.requireTenantUser(PERMISSION_MANAGE_CYCLES));
        return ApiResponse.ok(new PerformanceReviewEnvelopeDTO(reviewService.createReview(ctx, body)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<PerformanceReviewEnvelopeDTO> patchReview(
            @PathVariable String id,
            @Valid @RequestBody PerformanceReviewPatchRequestDTO body) {
        return ApiResponse.ok(new PerformanceReviewEnvelopeDTO(reviewService.patchReview(actorContext(), id, body)));
    }

    private ReviewActorContext actorContext() {
        return actorContext(currentUserProvider.requireTenantUser());
    }

    private static ReviewActorContext actorContext(CurrentUser user) {
        return new ReviewActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : List.copyOf(user.permissions()));
    }
}
