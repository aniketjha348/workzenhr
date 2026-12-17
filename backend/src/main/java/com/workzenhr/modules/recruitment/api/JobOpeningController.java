package com.workzenhr.modules.recruitment.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.recruitment.application.JobActorContext;
import com.workzenhr.modules.recruitment.application.JobCreateRequest;
import com.workzenhr.modules.recruitment.application.JobOpeningResponseDTO;
import com.workzenhr.modules.recruitment.application.JobPatchRequest;
import com.workzenhr.modules.recruitment.application.JobService;
import com.workzenhr.modules.recruitment.application.PagedResponse;
import com.workzenhr.modules.recruitment.application.JobOpeningDTO;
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
 * {@code /api/v1/tenant/recruitment/jobs} — port of {@code api/recruitment/jobs/route.ts} and
 * {@code api/recruitment/jobs/[id]/route.ts}.
 *
 * <p>Actor and tenant identity come from the authenticated session
 * ({@code CurrentUserProvider}); endpoints enforce {@code recruitment:read|write}.</p>
 */
@RestController
@RequestMapping("/api/v1/tenant/recruitment/jobs")
public class JobOpeningController {

    private final JobService jobService;
    private final CurrentUserProvider currentUserProvider;

    public JobOpeningController(JobService jobService, CurrentUserProvider currentUserProvider) {
        this.jobService = jobService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET — list with per-stage candidate counts. Query defaults mirror {@code JobListQuerySchema}. */
    @GetMapping
    public ApiResponse<PagedResponse<JobOpeningDTO>> listJobs(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser("recruitment:read");

        JobActorContext ctx = new JobActorContext(actor.tenantId(), actor.email(), actor.role());
        return ApiResponse.ok(jobService.listJobs(ctx, status, page, pageSize));
    }

    /** POST — creation (201 with {@code {job}}). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<JobOpeningResponseDTO> createJob(
            @Valid @RequestBody JobCreateRequest body) {
        currentUserProvider.requireTenantUser("recruitment:write");
        CurrentUser actor = currentUserProvider.requireTenantUser();

        JobActorContext ctx = new JobActorContext(actor.tenantId(), actor.email(), actor.role());
        return ApiResponse.ok(new JobOpeningResponseDTO(jobService.createJob(ctx, body)));
    }

    /** PATCH /{id} — partial fields and status transitions ({@code {job}}). */
    @PatchMapping("/{id}")
    public ApiResponse<JobOpeningResponseDTO> patchJob(
            @PathVariable String id,
            @Valid @RequestBody JobPatchRequest body) {
        currentUserProvider.requireTenantUser("recruitment:write");
        CurrentUser actor = currentUserProvider.requireTenantUser();

        JobActorContext ctx = new JobActorContext(actor.tenantId(), actor.email(), actor.role());
        return ApiResponse.ok(new JobOpeningResponseDTO(jobService.patchJob(ctx, id, body)));
    }
}
