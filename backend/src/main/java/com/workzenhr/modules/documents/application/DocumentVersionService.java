package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Version chain for a document (issue #116): every upload is preserved, the
 * newest supersedes the previous one, and any version can be downloaded by
 * id. Access rules are the same as the parent document (visibility tiers +
 * own documents).
 */
public interface DocumentVersionService {

    /**
     * POST /documents/{id}/versions (perm documents:write) — stores the new
     * bytes, appends version N+1 with the uploader/note, and moves the
     * register row to the new file. The previous version stays downloadable.
     */
    DocumentVersionDTO uploadNewVersion(
            DocumentActorContext ctx, String documentId, String fileName,
            String claimedMimeType, byte[] content, String note);

    /** GET /documents/{id}/versions — newest first, including the current one. */
    List<DocumentVersionDTO> listVersions(DocumentActorContext ctx, String documentId);

    /**
     * GET /documents/{id}/versions/{versionId}/download — same visibility
     * check as the document; logs DOWNLOAD_VERSION with the version id.
     */
    DocumentDownloadResult downloadVersion(
            DocumentActorContext ctx, String documentId, String versionId, String ip);
}
