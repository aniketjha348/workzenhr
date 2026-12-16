package com.workzenhr.modules.communications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.communications.application.CreatePollRequest;
import com.workzenhr.modules.communications.application.DeleteResponse;
import com.workzenhr.modules.communications.application.PatchPollRequest;
import com.workzenhr.modules.communications.application.PollActorContext;
import com.workzenhr.modules.communications.application.PollListResponse;
import com.workzenhr.modules.communications.application.PollResponse;
import com.workzenhr.modules.communications.application.PollService;
import com.workzenhr.modules.communications.application.VotePollRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Real paths from TS {@code src/app/api/v1/tenant/polls/**} (thin stubs
 * re-exporting {@code modules/communications/api/polls/**}). Delegates only;
 * polls:vote / polls:manage permission gates and maintenance checks from the
 * TS routes are TODOs for the auth integration. Actor identity is currently
 * read from placeholder X-* headers and must be replaced by the session
 * context when the auth module lands - do not trust these headers in prod.
 */
@RestController
@RequestMapping("/api/v1/tenant/polls")
public class PollController {

    private final PollService pollService;
    private final CurrentUserProvider currentUserProvider;

    public PollController(PollService pollService, CurrentUserProvider currentUserProvider) {
        this.pollService = pollService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/polls - TS requires polls:vote. */
    @GetMapping
    public ApiResponse<PollListResponse> listPolls() {
        return ApiResponse.ok(pollService.listPolls(
                context()));
    }

    /** POST /api/v1/tenant/polls - TS requires polls:manage; returns 201. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PollResponse> createPoll(
            @Valid @RequestBody CreatePollRequest request) {
        currentUserProvider.requireTenantUser("polls:manage");
        return ApiResponse.ok(pollService.createPoll(
                context(), request));
    }

    /** PATCH /api/v1/tenant/polls/{id} - { action: close|reopen }; TS requires polls:manage. */
    @PatchMapping("/{id}")
    public ApiResponse<PollResponse> patchPoll(
            @PathVariable String id,
            @Valid @RequestBody PatchPollRequest request) {
        currentUserProvider.requireTenantUser("polls:manage");
        return ApiResponse.ok(pollService.patchPoll(
                context(), id, request));
    }

    /** DELETE /api/v1/tenant/polls/{id} - soft delete; TS requires polls:manage. */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteResponse> deletePoll(
            @PathVariable String id
            ) {
        currentUserProvider.requireTenantUser("polls:manage");
        return ApiResponse.ok(pollService.deletePoll(
                context(), id));
    }

    /** POST /api/v1/tenant/polls/{id}/vote - cast/change vote; TS requires polls:vote. */
    @PostMapping("/{id}/vote")
    public ApiResponse<PollResponse> votePoll(
            @PathVariable String id,
            @Valid @RequestBody VotePollRequest request) {
        currentUserProvider.requireTenantUser("polls:vote");
        return ApiResponse.ok(pollService.votePoll(
                context(), id, request));
    }

    private PollActorContext context() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return new PollActorContext(actor.tenantId(),
                actor.email(),
                actor.role(),
                actor.userId(),
                null);
    }
}
