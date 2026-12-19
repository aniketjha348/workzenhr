package com.workzenhr.modules.documents.application;

/**
 * Row shape returned by GET /documents/{id}/access-logs. {@code actorEmail} is
 * stamped at write time (V41); it is {@code null} on rows written before the
 * column existed, where the UI falls back to the member id.
 * {@code documentVersionId} (V64) identifies the version downloaded, or null
 * for the document row / legacy entries.
 */
public record DocumentAccessLogDTO(String id, String userId, String action, String ip,
                                   String createdAt, String actorEmail, String documentVersionId) {

    /** Pre-V64 shape (legacy callers/tests): no actor email or version. */
    public DocumentAccessLogDTO(String id, String userId, String action, String ip, String createdAt) {
        this(id, userId, action, ip, createdAt, null, null);
    }

    /** Pre-V64 shape with the V41 actor email. */
    public DocumentAccessLogDTO(String id, String userId, String action, String ip, String createdAt,
                                String actorEmail) {
        this(id, userId, action, ip, createdAt, actorEmail, null);
    }
}
