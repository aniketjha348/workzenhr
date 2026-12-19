package com.workzenhr.modules.performance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.performance.application.Feedback360AggregateDTO;
import com.workzenhr.modules.performance.application.Feedback360DTO;
import com.workzenhr.modules.performance.application.Feedback360Service;
import com.workzenhr.modules.performance.application.FeedbackRequestCreateDTO;
import com.workzenhr.modules.performance.application.FeedbackSubmitRequestDTO;
import com.workzenhr.modules.performance.application.ReviewActorContext;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 360 feedback API (issue #113): the rater inbox, rater invitations, response
 * submission and threshold-gated aggregation. Anonymity and permission rules
 * live in {@link Feedback360Service}.
 */
@RestController
@RequestMapping("/api/v1/tenant/performance")
@Validated
public class Feedback360Controller {

    private final Feedback360Service feedbackService;
    private final CurrentUserProvider currentUserProvider;

    public Feedback360Controller(Feedback360Service feedbackService, CurrentUserProvider currentUserProvider) {
        this.feedbackService = feedbackService;
        this.currentUserProvider = currentUserProvider;
    }

    /** Pending 360 requests assigned to the signed-in employee. */
    @GetMapping("/feedback/mine")
    public ApiResponse<List<Feedback360DTO>> listMyRequests() {
        return ApiResponse.ok(feedbackService.listMyRequests(actorContext()));
    }

    /** The rater answers one request. */
    @PatchMapping("/feedback/{id}")
    public ApiResponse<Feedback360DTO> submitFeedback(
            @PathVariable String id,
            @Valid @RequestBody FeedbackSubmitRequestDTO body) {
        return ApiResponse.ok(feedbackService.submitFeedback(actorContext(), id, body));
    }

    /** Invite peers/reportees/manager to rate one participant. */
    @PostMapping("/cycles/{cycleId}/participants/{participantId}/feedback-requests")
    public ApiResponse<List<Feedback360DTO>> requestFeedback(
            @PathVariable String cycleId,
            @PathVariable String participantId,
            @Valid @RequestBody FeedbackRequestCreateDTO body) {
        return ApiResponse.ok(feedbackService.requestFeedback(
                actorContext(), cycleId, participantId, body));
    }

    /** Aggregated result, visible only above the anonymity threshold. */
    @GetMapping("/cycles/{cycleId}/participants/{participantId}/feedback-aggregate")
    public ApiResponse<Feedback360AggregateDTO> aggregate(
            @PathVariable String cycleId,
            @PathVariable String participantId) {
        return ApiResponse.ok(feedbackService.aggregate(actorContext(), cycleId, participantId));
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
