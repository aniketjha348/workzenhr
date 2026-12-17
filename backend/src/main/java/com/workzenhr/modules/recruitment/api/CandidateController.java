package com.workzenhr.modules.recruitment.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.recruitment.application.CandidateActorContext;
import com.workzenhr.modules.recruitment.application.CandidateCreateRequest;
import com.workzenhr.modules.recruitment.application.CandidateDTO;
import com.workzenhr.modules.recruitment.application.CandidatePatchRequest;
import com.workzenhr.modules.recruitment.application.CandidatePatchResponseDTO;
import com.workzenhr.modules.recruitment.application.CandidateResponseDTO;
import com.workzenhr.modules.recruitment.application.CandidateService;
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
 * {@code /api/v1/tenant/recruitment/candidates} — port of {@code api/recruitment/candidates/route.ts}
 * and {@code api/recruitment/candidates/[id]/route.ts}.
 *
 * <p>Actor and tenant identity come from the authenticated session
 * ({@code CurrentUserProvider}); every endpoint enforces {@code recruitment:read|write}, and PATCH
 * with {@code createEmployee=true} additionally requires {@code employees:write}
 * (TS {@code SEC-04} rule in the [id] route).</p>
 */
@RestController
@RequestMapping("/api/v1/tenant/recruitment/candidates")
public class CandidateController {

    private final CandidateService candidateService;
    private final CurrentUserProvider currentUserProvider;

    public CandidateController(CandidateService candidateService, CurrentUserProvider currentUserProvider) {
        this.candidateService = candidateService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET — searchable list with job title. Defaults mirror {@code CandidateListQuerySchema} (pageSize 20). */
    @GetMapping
    public ApiResponse<PagedResponse<CandidateDTO>> listCandidates(
            @RequestParam(required = false) String jobId,
            @RequestParam(required = false) String stage,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        CurrentUser actor = currentUserProvider.requireTenantUser("recruitment:read");

        CandidateActorContext ctx = new CandidateActorContext(actor.tenantId(), actor.email(), actor.role());
        return ApiResponse.ok(candidateService.listCandidates(ctx, jobId, stage, search, page, pageSize));
    }

    /** POST — creation (201 with {@code {candidate}}; 409 on duplicate email per job). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CandidateResponseDTO> createCandidate(
            @Valid @RequestBody CandidateCreateRequest body) {
        currentUserProvider.requireTenantUser("recruitment:write");
        CurrentUser actor = currentUserProvider.requireTenantUser();

        CandidateActorContext ctx = new CandidateActorContext(actor.tenantId(), actor.email(), actor.role());
        return ApiResponse.ok(new CandidateResponseDTO(candidateService.createCandidate(ctx, body)));
    }

    /** PATCH /{id} — stage moves / rating / notes / summary / optional hire ({@code {candidate, employeeId?}}). */
    @PatchMapping("/{id}")
    public ApiResponse<CandidatePatchResponseDTO> patchCandidate(
            @PathVariable String id,
            @Valid @RequestBody CandidatePatchRequest body) {
        currentUserProvider.requireTenantUser("recruitment:write");
        if (Boolean.TRUE.equals(body.createEmployee())) {
            // TS SEC-04: hiring a candidate into an employee profile is also an
            // employees:write action, not just recruitment:write.
            currentUserProvider.requireTenantUser("employees:write");
        }
        CurrentUser actor = currentUserProvider.requireTenantUser();

        CandidateActorContext ctx = new CandidateActorContext(actor.tenantId(), actor.email(), actor.role());
        return ApiResponse.ok(candidateService.patchCandidate(ctx, id, body));
    }
}
