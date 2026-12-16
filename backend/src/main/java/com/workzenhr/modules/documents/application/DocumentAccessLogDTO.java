package com.workzenhr.modules.documents.application;

/**
 * Row shape returned by GET /documents/{id}/access-logs. {@code actorEmail} is
 * stamped at write time (V41); it is {@code null} on rows written before the
 * column existed, where the UI falls back to the member id.
 */
public record DocumentAccessLogDTO(String id, String userId, String action, String ip,
                                   String createdAt, String actorEmail) {

    /** Pre-V41 shape (legacy callers/tests): no actor email. */
    public DocumentAccessLogDTO(String id, String userId, String action, String ip, String createdAt) {
        this(id, userId, action, ip, createdAt, null);
    }
}
