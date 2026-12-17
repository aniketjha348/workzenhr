package com.workzenhr.modules.communications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.communications.application.AckResponse;
import com.workzenhr.modules.communications.application.AnnouncementActorContext;
import com.workzenhr.modules.communications.application.AnnouncementCreateResponse;
import com.workzenhr.modules.communications.application.AnnouncementListResponse;
import com.workzenhr.modules.communications.application.AnnouncementPatchResponse;
import com.workzenhr.modules.communications.application.AnnouncementService;
import com.workzenhr.modules.communications.application.CreateAnnouncementRequest;
import com.workzenhr.modules.communications.application.DeleteResponse;
import com.workzenhr.modules.communications.application.PatchAnnouncementRequest;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import jakarta.validation.Valid;
import java.util.Arrays;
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
 * Real paths from TS {@code src/app/api/v1/tenant/announcements/**} (thin
 * stubs re-exporting {@code modules/communications/api/announcements/**}).
 * Actor and tenant identity are resolved server-side from the authenticated
 * session ({@link CurrentUserProvider}); client headers are never trusted.
 * Permission gates are enforced per endpoint.
 */
@RestController
@RequestMapping("/api/v1/tenant/announcements")
public class AnnouncementController {

    private final AnnouncementService announcementService;
    private final CurrentUserProvider currentUserProvider;
    private EmployeeDirectoryPort employeeDirectoryPort;

    public AnnouncementController(AnnouncementService announcementService, CurrentUserProvider currentUserProvider) {
        this.announcementService = announcementService;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * Optional setter keeps the communications module dependent only on the
     * platform-owned port; the adapter itself remains employees-owned.
     */
    @Autowired(required = false)
    public void setEmployeeDirectoryPort(EmployeeDirectoryPort employeeDirectoryPort) {
        this.employeeDirectoryPort = employeeDirectoryPort;
    }

    /** GET /api/v1/tenant/announcements?page=&amp;pageSize= (TS: AnnouncementListQuerySchema). */
    @GetMapping
    public ApiResponse<AnnouncementListResponse> listAnnouncements(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize) {
        return ApiResponse.ok(announcementService.listAnnouncements(
                context(), page, pageSize));
    }

    /** POST /api/v1/tenant/announcements - TS requires announcements:write; returns 201. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AnnouncementCreateResponse> createAnnouncement(
            @Valid @RequestBody CreateAnnouncementRequest request) {
        currentUserProvider.requireTenantUser("announcements:write");
        return ApiResponse.ok(announcementService.createAnnouncement(
                context(), request));
    }

    /** PATCH /api/v1/tenant/announcements/{id} - pin/unpin. */
    @PatchMapping("/{id}")
    public ApiResponse<AnnouncementPatchResponse> patchAnnouncement(
            @PathVariable String id,
            @Valid @RequestBody PatchAnnouncementRequest request) {
        currentUserProvider.requireTenantUser("announcements:write");
        return ApiResponse.ok(announcementService.patchAnnouncement(
                context(), id, request));
    }

    /** DELETE /api/v1/tenant/announcements/{id} - soft delete. */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteResponse> deleteAnnouncement(
            @PathVariable String id
            ) {
        currentUserProvider.requireTenantUser("announcements:write");
        return ApiResponse.ok(announcementService.deleteAnnouncement(
                context(), id));
    }

    /** POST /api/v1/tenant/announcements/{id}/ack - idempotent acknowledgement. */
    @PostMapping("/{id}/ack")
    public ApiResponse<AckResponse> ackAnnouncement(
            @PathVariable String id
            ) {
        return ApiResponse.ok(announcementService.ackAnnouncement(
                context(), id));
    }

    private AnnouncementActorContext context() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        String departmentId = actor.employeeId() == null || actor.employeeId().isBlank()
                || employeeDirectoryPort == null
                ? null
                : employeeDirectoryPort.departmentIdOf(actor.tenantId(), actor.employeeId()).orElse(null);
        return new AnnouncementActorContext(actor.tenantId(),
                actor.email(),
                actor.role(),
                actor.userId(),
                departmentId,
                actor.permissions() == null ? java.util.List.of() : actor.permissions());
    }
}
