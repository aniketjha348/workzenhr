package com.workzenhr.modules.communications.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.communications.application.AckResponse;
import com.workzenhr.modules.communications.application.AnnouncementActorContext;
import com.workzenhr.modules.communications.application.AnnouncementAttachmentDTO;
import com.workzenhr.modules.communications.application.AnnouncementAttachmentDownload;
import com.workzenhr.modules.communications.application.AnnouncementCommentDTO;
import com.workzenhr.modules.communications.application.AnnouncementCommentListResponse;
import com.workzenhr.modules.communications.application.AnnouncementCreateResponse;
import com.workzenhr.modules.communications.application.AnnouncementListResponse;
import com.workzenhr.modules.communications.application.AnnouncementPatchResponse;
import com.workzenhr.modules.communications.application.AnnouncementService;
import com.workzenhr.modules.communications.application.CreateAnnouncementCommentRequest;
import com.workzenhr.modules.communications.application.CreateAnnouncementRequest;
import com.workzenhr.modules.communications.application.DeleteResponse;
import com.workzenhr.modules.communications.application.ModerateCommentRequest;
import com.workzenhr.modules.communications.application.PatchAnnouncementRequest;
import com.workzenhr.modules.communications.application.ReactionSummaryResponse;
import com.workzenhr.modules.communications.application.ReadResponse;
import com.workzenhr.modules.communications.application.ToggleReactionRequest;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.multipart.MultipartFile;

/**
 * Real paths from TS {@code src/app/api/v1/tenant/announcements/**}, extended
 * with the engagement-depth routes from issue #117 (read receipts,
 * attachments, comments/moderation, reactions).
 *
 * <p>Actor and tenant identity are resolved server-side from the authenticated
 * session ({@link CurrentUserProvider}); client headers are never trusted.
 * Permission gates are enforced per endpoint, with author-or-write checks in
 * the service for mutations that an author may perform without the role
 * permission.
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

    /** PATCH /api/v1/tenant/announcements/{id} - pin, reschedule, audience. */
    @PatchMapping("/{id}")
    public ApiResponse<AnnouncementPatchResponse> patchAnnouncement(
            @PathVariable String id,
            @Valid @RequestBody PatchAnnouncementRequest request) {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(announcementService.patchAnnouncement(
                context(), id, request));
    }

    /** DELETE /api/v1/tenant/announcements/{id} - soft delete. */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteResponse> deleteAnnouncement(
            @PathVariable String id) {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(announcementService.deleteAnnouncement(
                context(), id));
    }

    /** POST /api/v1/tenant/announcements/{id}/ack - idempotent acknowledgement. */
    @PostMapping("/{id}/ack")
    public ApiResponse<AckResponse> ackAnnouncement(
            @PathVariable String id) {
        return ApiResponse.ok(announcementService.ackAnnouncement(
                context(), id));
    }

    /** POST /api/v1/tenant/announcements/{id}/read - idempotent read receipt. */
    @PostMapping("/{id}/read")
    public ApiResponse<ReadResponse> markRead(
            @PathVariable String id) {
        return ApiResponse.ok(announcementService.markRead(
                context(), id));
    }

    /** POST /api/v1/tenant/announcements/{id}/attachments - multipart file upload. */
    @PostMapping("/{id}/attachments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AnnouncementAttachmentDTO> uploadAttachment(
            @PathVariable String id,
            @RequestParam("file") MultipartFile file) throws IOException {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(announcementService.addAttachment(
                context(), id, file.getOriginalFilename(), file.getContentType(), file.getBytes()));
    }

    /** GET /api/v1/tenant/announcements/{id}/attachments/{attachmentId} - stream bytes. */
    @GetMapping("/{id}/attachments/{attachmentId}")
    public ResponseEntity<byte[]> downloadAttachment(
            @PathVariable String id,
            @PathVariable String attachmentId) {
        AnnouncementAttachmentDownload download =
                announcementService.downloadAttachment(context(), id, attachmentId);
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(download.contentType());
        } catch (RuntimeException ignored) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.fileName() == null ? "attachment" : download.fileName(),
                        StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(download.content());
    }

    /** DELETE /api/v1/tenant/announcements/{id}/attachments/{attachmentId}. */
    @DeleteMapping("/{id}/attachments/{attachmentId}")
    public ApiResponse<DeleteResponse> deleteAttachment(
            @PathVariable String id,
            @PathVariable String attachmentId) {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(announcementService.deleteAttachment(
                context(), id, attachmentId));
    }

    /** GET /api/v1/tenant/announcements/{id}/comments - hidden rows only for managers. */
    @GetMapping("/{id}/comments")
    public ApiResponse<AnnouncementCommentListResponse> listComments(
            @PathVariable String id) {
        return ApiResponse.ok(announcementService.listComments(
                context(), id));
    }

    /** POST /api/v1/tenant/announcements/{id}/comments. */
    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AnnouncementCommentDTO> addComment(
            @PathVariable String id,
            @Valid @RequestBody CreateAnnouncementCommentRequest request) {
        return ApiResponse.ok(announcementService.addComment(
                context(), id, request));
    }

    /** PATCH /api/v1/tenant/announcements/{id}/comments/{commentId} - hide/restore. */
    @PatchMapping("/{id}/comments/{commentId}")
    public ApiResponse<AnnouncementCommentDTO> moderateComment(
            @PathVariable String id,
            @PathVariable String commentId,
            @Valid @RequestBody ModerateCommentRequest request) {
        return ApiResponse.ok(announcementService.moderateComment(
                context(), id, commentId, request));
    }

    /** POST /api/v1/tenant/announcements/{id}/reactions - toggle one emoji. */
    @PostMapping("/{id}/reactions")
    public ApiResponse<ReactionSummaryResponse> toggleReaction(
            @PathVariable String id,
            @Valid @RequestBody ToggleReactionRequest request) {
        return ApiResponse.ok(announcementService.toggleReaction(
                context(), id, request));
    }

    private AnnouncementActorContext context() {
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
        return new AnnouncementActorContext(actor.tenantId(),
                actor.email(),
                actor.role(),
                actor.userId(),
                departmentId,
                actor.permissions() == null ? java.util.List.of() : actor.permissions(),
                locationId,
                designationId);
    }
}
