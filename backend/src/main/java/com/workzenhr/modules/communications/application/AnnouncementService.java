package com.workzenhr.modules.communications.application;

/**
 * Announcements domain operations - port of
 * services/announcement.service.server.ts plus the engagement-depth surface
 * from issue #117 (read receipts, attachments, comments, reactions,
 * scheduling, custom audiences).
 *
 * <p>Visibility: ALL audience, DEPARTMENT targeting the caller's department,
 * or CUSTOM matching one of the caller's org dimensions (department /
 * location / designation). Publish requires announcements:write; patch/delete
 * are author-or-announcements:write; ack/read are any member who can see the
 * announcement and are idempotent. Attachment bytes live in object storage
 * through the foundation {@code ObjectStoragePort}.
 */
public interface AnnouncementService {

    /** GET /announcements - visible list with ack/read stats. Defaults: page 1, pageSize 15. */
    AnnouncementListResponse listAnnouncements(AnnouncementActorContext ctx, Integer page, Integer pageSize);

    /** POST /announcements - publish (or schedule) + fan-out notifications. */
    AnnouncementCreateResponse createAnnouncement(AnnouncementActorContext ctx, CreateAnnouncementRequest request);

    /** PATCH /announcements/{id} - pin/unpin, reschedule, replace audience; author or announcements:write. */
    AnnouncementPatchResponse patchAnnouncement(AnnouncementActorContext ctx, String id, PatchAnnouncementRequest request);

    /** DELETE /announcements/{id} - soft delete; author or announcements:write. */
    DeleteResponse deleteAnnouncement(AnnouncementActorContext ctx, String id);

    /** POST /announcements/{id}/ack - idempotent acknowledgement by a member who can see it. */
    AckResponse ackAnnouncement(AnnouncementActorContext ctx, String id);

    /** POST /announcements/{id}/read - idempotent read receipt; returns the fresh read count. */
    ReadResponse markRead(AnnouncementActorContext ctx, String id);

    /** POST /announcements/{id}/attachments - store a file and return its metadata. */
    AnnouncementAttachmentDTO addAttachment(AnnouncementActorContext ctx, String id,
                                            String fileName, String contentType, byte[] content);

    /** GET /announcements/{id}/attachments/{attachmentId} - bytes for a visible announcement. */
    AnnouncementAttachmentDownload downloadAttachment(AnnouncementActorContext ctx, String id, String attachmentId);

    /** DELETE /announcements/{id}/attachments/{attachmentId} - metadata + stored bytes. */
    DeleteResponse deleteAttachment(AnnouncementActorContext ctx, String id, String attachmentId);

    /** GET /announcements/{id}/comments - hidden comments only for managers. */
    AnnouncementCommentListResponse listComments(AnnouncementActorContext ctx, String id);

    /** POST /announcements/{id}/comments - add a comment as the caller. */
    AnnouncementCommentDTO addComment(AnnouncementActorContext ctx, String id, CreateAnnouncementCommentRequest request);

    /** PATCH /announcements/{id}/comments/{commentId} - hide/restore; author or announcements:write. */
    AnnouncementCommentDTO moderateComment(AnnouncementActorContext ctx, String id, String commentId,
                                           ModerateCommentRequest request);

    /** POST /announcements/{id}/reactions - toggle the caller's emoji and return the summary. */
    ReactionSummaryResponse toggleReaction(AnnouncementActorContext ctx, String id, ToggleReactionRequest request);
}
