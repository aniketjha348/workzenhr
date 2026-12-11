package com.workzenhr.modules.documents.application;

/** Row shape returned by GET /documents/{id}/access-logs (see document-access.service.server.ts). */
public record DocumentAccessLogDTO(String id, String userId, String action, String ip, String createdAt) {
}
