package com.workzenhr.modules.communications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.communications.application.CreateFeedPostRequest;
import com.workzenhr.modules.communications.application.DeleteResponse;
import com.workzenhr.modules.communications.application.FeedActorContext;
import com.workzenhr.modules.communications.application.FeedPostDTO;
import com.workzenhr.modules.communications.application.FeedResponse;
import com.workzenhr.modules.communications.application.FeedService;
import com.workzenhr.modules.communications.application.FeedSettingsResponse;
import com.workzenhr.modules.communications.application.ToggleReactionRequest;
import com.workzenhr.modules.communications.application.UpdateFeedSettingsRequest;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * Employee engagement home feed (issue #117): tenant social posts with
 * reactions, birthday/anniversary greeting cards and pinned announcements.
 * Viewing and posting use the existing {@code announcements:read} permission;
 * feed settings and moderation use {@code announcements:write}.
 */
@RestController
@RequestMapping("/api/v1/tenant/feed")
public class FeedController {

    private final FeedService feedService;
    private final CurrentUserProvider currentUserProvider;
    private EmployeeDirectoryPort employeeDirectoryPort;

    public FeedController(FeedService feedService, CurrentUserProvider currentUserProvider) {
        this.feedService = feedService;
        this.currentUserProvider = currentUserProvider;
    }

    @Autowired(required = false)
    public void setEmployeeDirectoryPort(EmployeeDirectoryPort employeeDirectoryPort) {
        this.employeeDirectoryPort = employeeDirectoryPort;
    }

    @GetMapping
    public ApiResponse<FeedResponse> getFeed(@RequestParam(required = false) Integer page,
                                             @RequestParam(required = false) Integer pageSize) {
        currentUserProvider.requireTenantUser("announcements:read");
        return ApiResponse.ok(feedService.getFeed(context(), page, pageSize));
    }

    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FeedPostDTO> createPost(@Valid @RequestBody CreateFeedPostRequest request) {
        currentUserProvider.requireTenantUser("announcements:read");
        return ApiResponse.ok(feedService.createPost(context(), request));
    }

    @PostMapping("/posts/{postId}/reactions")
    public ApiResponse<FeedPostDTO> toggleReaction(@PathVariable String postId,
                                                   @Valid @RequestBody ToggleReactionRequest request) {
        currentUserProvider.requireTenantUser("announcements:read");
        return ApiResponse.ok(feedService.toggleReaction(context(), postId, request));
    }

    @DeleteMapping("/posts/{postId}")
    public ApiResponse<DeleteResponse> deletePost(@PathVariable String postId) {
        currentUserProvider.requireTenantUser("announcements:read");
        return ApiResponse.ok(feedService.deletePost(context(), postId));
    }

    @PatchMapping("/settings")
    public ApiResponse<FeedSettingsResponse> updateSettings(@Valid @RequestBody UpdateFeedSettingsRequest request) {
        currentUserProvider.requireTenantUser("announcements:write");
        return ApiResponse.ok(feedService.updateSettings(context(), request));
    }

    private FeedActorContext context() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        String departmentId = null;
        String locationId = null;
        String designationId = null;
        if (actor.employeeId() != null && !actor.employeeId().isBlank() && employeeDirectoryPort != null) {
            departmentId = employeeDirectoryPort.departmentIdOf(actor.tenantId(), actor.employeeId()).orElse(null);
            EmployeeDirectoryPort.AudienceFacts facts = employeeDirectoryPort
                    .audienceFacts(actor.tenantId(), actor.employeeId()).orElse(null);
            if (facts != null) {
                departmentId = facts.departmentId() != null ? facts.departmentId() : departmentId;
                locationId = facts.locationId();
                designationId = facts.designationId();
            }
        }
        List<String> permissions = actor.permissions() == null ? List.of() : actor.permissions();
        return new FeedActorContext(actor.tenantId(), actor.email(), actor.role(), actor.userId(),
                actor.employeeId(), departmentId, locationId, designationId, permissions);
    }
}
