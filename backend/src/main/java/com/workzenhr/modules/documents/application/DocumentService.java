package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Documents operations — port of the {@code document.service.server.ts}
 * barrel ({@code document-query} / {@code document-manage} /
 * {@code document-access} services). Interface only; the implementation
 * (visibility predicates pushed into SQL, media-type sniffing from bytes —
 * never the client-claimed type — via the TS {@code media-sniff} rules,
 * orphan cleanup on insert failure, best-effort access-log write, tenant
 * audit) is written in the integration wave. Permission/maintenance gates
 * that TS enforces in routes (documents:write on upload/delete,
 * documents:write-or-read_all on access-logs) are called out per method.
 */
public interface DocumentService {

    /**
     * GET /documents — paginated, visibility-filtered register
     * (defaults page 1, pageSize 24; expiring="1" = expires within 45 days;
     * search matches document name and linked employee name).
     */
    DocumentListResponse listDocuments(DocumentActorContext ctx, DocumentListQuery query);

    /**
     * POST /documents (perm documents:write, 5 MB cap enforced at the edge) —
     * verify the real media type from the bytes, store via
     * {@link DocumentStorageService}, then insert the row; the orphaned
     * object is removed if the insert fails. {@code claimedMimeType} is
     * attacker-controlled and only honoured for container/text formats.
     */
    DocumentDTO uploadDocument(
            DocumentActorContext ctx, String fileName, String claimedMimeType, byte[] content, DocumentUploadInput fields);

    /** DELETE /documents/{id} (perm documents:write) — soft delete + best-effort storage purge. */
    void deleteDocument(DocumentActorContext ctx, String id);

    /**
     * GET /documents/{id}/download — visibility-checked; writes a
     * best-effort DOWNLOAD access log (a log failure must not block a lawful
     * download) and returns a presigned URL in this port (TS streams bytes).
     */
    DocumentDownloadResult downloadDocument(DocumentActorContext ctx, String id, String ip);

    /**
     * GET /documents/{id}/access-logs — requires documents:write or
     * documents:read_all AND document visibility access; latest 50 rows.
     */
    List<DocumentAccessLogDTO> listDocumentAccessLogs(DocumentActorContext ctx, String id);
}
