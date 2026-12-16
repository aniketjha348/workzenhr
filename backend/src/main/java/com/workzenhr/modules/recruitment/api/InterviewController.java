package com.workzenhr.modules.recruitment.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.recruitment.application.InterviewActorContext;
import com.workzenhr.modules.recruitment.application.InterviewCreateRequest;
import com.workzenhr.modules.recruitment.application.InterviewDTO;
import com.workzenhr.modules.recruitment.application.InterviewPatchRequest;
import com.workzenhr.modules.recruitment.application.InterviewResponseDTO;
import com.workzenhr.modules.recruitment.application.InterviewService;
import com.workzenhr.modules.recruitment.application.PagedResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/v1/tenant/recruitment/interviews} — port of {@code api/recruitment/interviews/route.ts}
 * and {@code api/recruitment/interviews/[id]/route.ts}.
 *
 * <p>TODO(auth integration): placeholder {@code X-Tenant-Id}/{@code X-Actor-*} headers (including
 * {@code X-Actor-User-Id}, used to exclude the scheduler from the notification) stand in for
 * {@code requireTenantContext(recruitment:read|write)} plus the feature/maintenance gates.</p>
 */
@RestController
@RequestMapping("/api/v1/tenant/recruitment/interviews")
public class InterviewController {

    private final InterviewService interviewService;
    private final CurrentUserProvider currentUserProvider;

    public InterviewController(InterviewService interviewService, CurrentUserProvider currentUserProvider) {
        this.interviewService = interviewService;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * GET — list (optionally upcoming). Defaults mirror {@code InterviewListQuerySchema};
     * {@code upcoming} accepts the TS values {@code "1"}/{@code "true"} exactly.
     */
    @GetMapping
    public ApiResponse<PagedResponse<InterviewDTO>> listInterviews(
            @RequestParam(required = false) String candidateId,
            @RequestParam(required = false) String upcoming,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser();

        InterviewActorContext ctx = new InterviewActorContext(actor.tenantId(), actor.email(), actor.role(), actor.userId());
        boolean upcomingOnly = "1".equals(upcoming) || "true".equalsIgnoreCase(upcoming);
        return ApiResponse.ok(interviewService.listInterviews(ctx, candidateId, upcomingOnly, page, pageSize));
    }

    /** POST — scheduling (201 with {@code {interview}}). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<InterviewResponseDTO> createInterview(
            @Valid @RequestBody InterviewCreateRequest body) {
        currentUserProvider.requireTenantUser("recruitment:write");
        CurrentUser actor = currentUserProvider.requireTenantUser();

        InterviewActorContext ctx = new InterviewActorContext(actor.tenantId(), actor.email(), actor.role(), actor.userId());
        return ApiResponse.ok(new InterviewResponseDTO(interviewService.createInterview(ctx, body)));
    }

    /** PATCH /{id} — feedback, rating, outcome ({@code {interview}}). */
    @PatchMapping("/{id}")
    public ApiResponse<InterviewResponseDTO> patchInterview(
            @PathVariable String id,
            @Valid @RequestBody InterviewPatchRequest body) {
        currentUserProvider.requireTenantUser("recruitment:write");
        CurrentUser actor = currentUserProvider.requireTenantUser();

        InterviewActorContext ctx = new InterviewActorContext(actor.tenantId(), actor.email(), actor.role(), actor.userId());
        return ApiResponse.ok(new InterviewResponseDTO(interviewService.patchInterview(ctx, id, body)));
    }
}
