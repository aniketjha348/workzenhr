package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import com.workzenhr.modules.documents.domain.DocumentVersion;
import com.workzenhr.modules.documents.infrastructure.DocumentAccessLogRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentVersionRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Version-chain implementation (issue #116). Uploads use the same media
 * sniffing, 5 MB cap and storage-key rules as the initial document upload;
 * the version row is append-only and the parent row only ever points at the
 * newest version. The first version is written by
 * {@link DocumentServiceImpl#uploadDocument}, so a document has a complete
 * chain from creation.
 *
 * <p>Known limitation: the next version number is read from the parent
 * pointer, so two concurrent uploads for the same document surface a
 * {@code VERSION_CONFLICT} (409) thanks to the unique
 * {@code (document_id, version_number)} constraint instead of silently
 * overwriting; retrying is safe.
 */
@Service
public class DocumentVersionServiceImpl implements DocumentVersionService {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_NOTE = 500;

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentAccessLogRepository accessLogRepository;
    private final DocumentStorageService storageService;

    public DocumentVersionServiceImpl(DocumentRepository documentRepository,
                                      DocumentVersionRepository versionRepository,
                                      DocumentAccessLogRepository accessLogRepository,
                                      DocumentStorageService storageService) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.accessLogRepository = accessLogRepository;
        this.storageService = storageService;
    }

    @Override
    @Transactional
    public DocumentVersionDTO uploadNewVersion(DocumentActorContext ctx, String documentId, String fileName,
                                               String claimedMimeType, byte[] content, String note) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        Document document = findDocument(tenantId, documentId);
        requireAccess(ctx, document);
        String effectiveNote = note == null ? null : note.trim();
        if (effectiveNote != null && effectiveNote.length() > MAX_NOTE) {
            throw new BusinessException("Version note must be at most 500 characters.");
        }
        if (content == null || content.length == 0) {
            throw new BusinessException("Attach a file under the `file` field.");
        }
        if (content.length > MAX_BYTES) {
            throw new BusinessException("Documents are limited to 5 MB.");
        }
        String mimeType = DocumentServiceImpl.resolveDocumentMime(content, claimedMimeType);
        if (mimeType == null) {
            throw new BusinessException("UNSUPPORTED_TYPE", 422,
                    "Supported types: PDF, PNG, JPG, TXT, DOC, DOCX, XLS, XLSX.");
        }

        int current = document.getCurrentVersion() == null ? 1 : document.getCurrentVersion();
        int nextVersion = current + 1;
        String storagePath = storageService.generateKey(tenantId,
                fileName == null || fileName.isBlank() ? document.getName() : fileName);
        if (storagePath == null || storagePath.isBlank()) {
            // Defensive: an unconfigured/under-stubbed driver must not persist a
            // null path; build the TS key shape locally (same as initial upload).
            String safe = (fileName == null ? "" : fileName).replaceAll("[^a-zA-Z0-9._-]", "_");
            if (safe.isBlank() || safe.equals(".") || safe.equals("..")) {
                safe = "file";
            }
            if (safe.length() > 80) {
                safe = safe.substring(safe.length() - 80);
            }
            storagePath = tenantId + "/" + java.util.UUID.randomUUID() + "-" + safe;
        }
        storageService.put(storagePath, content, mimeType);

        Instant now = Instant.now();
        DocumentVersion version = new DocumentVersion();
        version.setTenantId(tenantId);
        version.setDocumentId(document.getId());
        version.setVersionNumber(nextVersion);
        version.setName(document.getName());
        version.setStoragePath(storagePath);
        version.setSizeBytes(content.length);
        version.setMimeType(mimeType);
        version.setUploadedBy(firstNonBlank(ctx.actorEmail(), ctx.userId(), "unknown"));
        version.setNote(effectiveNote);
        version.setCreatedAt(now);

        DocumentVersion saved;
        try {
            saved = versionRepository.save(version);
            document.setStoragePath(storagePath);
            document.setSizeBytes(content.length);
            document.setMimeType(mimeType);
            document.setUploadedBy(version.getUploadedBy());
            document.setCurrentVersion(nextVersion);
            documentRepository.save(document);
        } catch (DataIntegrityViolationException e) {
            cleanup(storagePath);
            throw new BusinessException("VERSION_CONFLICT", 409,
                    "A new version was uploaded concurrently; refresh and retry.");
        } catch (RuntimeException e) {
            cleanup(storagePath);
            throw e;
        }
        return toDTO(saved, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DocumentVersionDTO> listVersions(DocumentActorContext ctx, String documentId) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        Document document = findDocument(tenantId, documentId);
        requireAccess(ctx, document);
        int current = document.getCurrentVersion() == null ? 1 : document.getCurrentVersion();
        List<DocumentVersionDTO> rows = new ArrayList<>();
        for (DocumentVersion version : versionRepository
                .findByTenantIdAndDocumentIdOrderByVersionNumberDesc(tenantId, document.getId())) {
            rows.add(toDTO(version, version.getVersionNumber() != null && version.getVersionNumber() == current));
        }
        return rows;
    }

    @Override
    @Transactional
    public DocumentDownloadResult downloadVersion(
            DocumentActorContext ctx, String documentId, String versionId, String ip) {
        String tenantId = DocumentServiceImpl.requireTenant(ctx);
        Document document = findDocument(tenantId, documentId);
        requireAccess(ctx, document);
        DocumentVersion version = versionRepository
                .findByIdAndTenantIdAndDocumentId(versionId, tenantId, document.getId())
                .orElseThrow(() -> new BusinessException("VERSION_NOT_FOUND", 404, "Document version not found."));

        StoredObject stored;
        try {
            stored = storageService.get(version.getStoragePath());
        } catch (BusinessException e) {
            if (isNotFound(e)) {
                throw new BusinessException("FILE_MISSING", 404,
                        "The stored file could not be found. Contact support.");
            }
            throw e;
        }
        String downloadUrl;
        try {
            downloadUrl = storageService.presignDownloadUrl(version.getStoragePath(), 300);
        } catch (BusinessException e) {
            if (!"STORAGE_NOT_CONFIGURED".equals(e.errorCode())) {
                throw e;
            }
            downloadUrl = null;
        }

        try {
            DocumentAccessLog log = new DocumentAccessLog();
            log.setTenantId(tenantId);
            log.setDocumentId(document.getId());
            log.setDocumentVersionId(version.getId());
            log.setUserId(ctx.userId());
            log.setActorEmail(ctx.actorEmail());
            log.setAction("DOWNLOAD_VERSION");
            log.setIp(ip);
            log.setCreatedAt(Instant.now());
            accessLogRepository.save(log);
        } catch (RuntimeException e) {
            System.err.println("[documents] version access log write failed: " + e.getMessage());
        }

        long sizeBytes = stored != null ? stored.size()
                : (version.getSizeBytes() == null ? 0L : version.getSizeBytes().longValue());
        String filename = document.getName() == null ? "file"
                : document.getName().replaceAll("[^a-zA-Z0-9._-]", "_")
                        + "-v" + version.getVersionNumber();
        return new DocumentDownloadResult(filename, version.getMimeType(), downloadUrl, sizeBytes,
                stored == null ? new byte[0] : stored.content());
    }

    private Document findDocument(String tenantId, String documentId) {
        if (documentId == null || documentId.isBlank()) {
            throw new BusinessException("DOCUMENT_NOT_FOUND", 404, "Document not found.");
        }
        return documentRepository.findByIdAndTenantIdAndDeletedAtIsNull(documentId, tenantId)
                .orElseThrow(() -> new BusinessException("DOCUMENT_NOT_FOUND", 404, "Document not found."));
    }

    private static void requireAccess(DocumentActorContext ctx, Document document) {
        if (!DocumentServiceImpl.canAccessDocument(ctx, document.getEmployeeId(), document.getVisibility())) {
            throw new BusinessException("FORBIDDEN", 403, "You do not have access to this document.");
        }
    }

    private void cleanup(String storagePath) {
        try {
            storageService.delete(storagePath);
        } catch (RuntimeException cleanupFailure) {
            System.err.println("[documents] version orphan cleanup failed: " + cleanupFailure.getMessage());
        }
    }

    private static DocumentVersionDTO toDTO(DocumentVersion version, boolean current) {
        return new DocumentVersionDTO(
                version.getId(),
                version.getDocumentId(),
                version.getVersionNumber(),
                version.getName(),
                version.getSizeBytes() == null ? null : version.getSizeBytes().longValue(),
                version.getMimeType(),
                version.getUploadedBy(),
                version.getNote(),
                version.getCreatedAt() == null ? null : version.getCreatedAt().toString(),
                current);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static boolean isNotFound(BusinessException e) {
        if ("NOT_FOUND".equals(e.errorCode()) || "STORAGE_NOT_FOUND".equals(e.errorCode())) {
            return true;
        }
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(java.util.Locale.ROOT);
        return message.contains("not found");
    }
}
