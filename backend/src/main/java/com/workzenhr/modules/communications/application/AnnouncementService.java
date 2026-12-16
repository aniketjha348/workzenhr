package com.workzenhr.modules.communications.application;

/**
 * Announcements domain operations - interface mirroring
 * services/announcement.service.server.ts (implementation is a later wave).
 * Visibility: ALL audience, or DEPARTMENT targeting the caller's department.
 * Publish requires announcements:write (enforced at controller/auth layer in
 * TS); patch/delete are author-or-announcements:write; ack is any member who
 * can see the announcement and is idempotent with no audit entry.
 */
public interface AnnouncementService {

    /** GET /announcements - visible list with ack stats + publisher names. Defaults: page 1, pageSize 15. */
    AnnouncementListResponse listAnnouncements(AnnouncementActorContext ctx, Integer page, Integer pageSize);

    /** POST /announcements - publish + fan-out notifications (excluding publisher and DISABLED users). */
    AnnouncementCreateResponse createAnnouncement(AnnouncementActorContext ctx, CreateAnnouncementRequest request);

    /** PATCH /announcements/{id} - pin/unpin; author or announcements:write. */
    AnnouncementPatchResponse patchAnnouncement(AnnouncementActorContext ctx, String id, PatchAnnouncementRequest request);

    /** DELETE /announcements/{id} - soft delete; author or announcements:write. */
    DeleteResponse deleteAnnouncement(AnnouncementActorContext ctx, String id);

    /** POST /announcements/{id}/ack - idempotent acknowledgement by a member who can see it. */
    AckResponse ackAnnouncement(AnnouncementActorContext ctx, String id);
}
