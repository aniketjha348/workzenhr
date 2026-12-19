package com.workzenhr.modules.documents.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.documents.domain.Document;
import com.workzenhr.modules.documents.domain.DocumentAccessLog;
import com.workzenhr.modules.documents.domain.DocumentVersion;
import com.workzenhr.modules.documents.infrastructure.DocumentAccessLogRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentRepository;
import com.workzenhr.modules.documents.infrastructure.DocumentVersionRepository;
import com.workzenhr.platform.tenant.EmployeeProfilePort;
import org.springframework.beans.factory.annotation.Autowired;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation of {@link DocumentService} — port of TS
 * {@code document-query/-manage/-access/-dto} services, per master prompt
 * §3.14 (private storage, signed URLs only after checks, access logs).
 *
 * <p>Behaviour mirrored from TS:
 * <ul>
 *   <li><b>Upload:</b> field validation per the zod upload schema (name
 *       1..160 trimmed; category/visibility enums, visibility default HR;
 *       calendar-valid {@code YYYY-MM-DD} expiry), 5 MB cap (controller also
 *       enforces it), and real media-type verification from the bytes via the
 *       TS {@code media-sniff} rules — the claimed type is never trusted
 *       alone. The object is stored first and the row inserted second; a
 *       failed insert removes the orphaned object. Employee existence/name
 *       resolution is employees-module data (DTO {@code employeeName} stays
 *       {@code null} until that integration lands) and is not faked.</li>
 *   <li><b>List:</b> tenant-scoped paginated register (page 1 / pageSize 24
 *       defaults, pageSize clamped to 100) via the tenant-scoped repository
 *       queries, narrowed in memory by the TS visibility tiers, document-name
 *       search and the {@code expiring=1} (45 days) filter. The skeleton
 *       repository has no combined category+employee/search/visibility
 *       queries, so narrowing happens on the fetched page — pages can be
 *       short and {@code total} is the repository total for the base query
 *       (documented limitation, not hidden). Employee-name search tokens
 *       (TS joins the employees module) are deferred with that module.</li>
 *   <li><b>Download:</b> tenant + visibility check first, then the stored
 *       bytes are fetched through the storage service (proving the object
 *       exists), then a presigned URL is requested — with the local driver
 *       that honestly surfaces {@code STORAGE_NOT_CONFIGURED} (501) rather
 *       than a fake URL, and only after the checks pass is a best-effort
 *       {@code DOWNLOAD} access-log row written (a log failure never blocks
 *       a lawful download). TS streams the fetched bytes with safe response
 *       headers; this port's controller is a presign stub (see
 *       {@code DocumentController.download}) and stays unchanged in this wave.</li>
 *   <li><b>Delete:</b> soft-delete the row, then best-effort storage purge
 *       (a purge failure is logged to stderr, as TS {@code console.error},
 *       and never resurrects the row). <b>Access logs:</b> management
 *       permission ({@code documents:write} or {@code documents:read_all})
 *       plus visibility, latest 50 rows.</li>
 * </ul>
 *
 * <p>Route-level permission/maintenance gates from TS ({@code documents:write}
 * on upload/delete) are enforced by the auth integration, not here — mirroring
 * the TS split where those gates live in routes while visibility/access-log
 * rules live in the service. Tenant audits ({@code document.uploaded/deleted})
 * are deferred to the audit module.
 */
@Service
public class DocumentServiceImpl implements DocumentService {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int EXPIRING_WINDOW_DAYS = 45;

    private static final Set<String> VISIBILITIES = Set.of("ALL", "HR", "PAYROLL", "MANAGERS");

    private static final Set<String> ZIP_OFFICE = Set.of(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final Set<String> OLE_OFFICE = Set.of(
            "application/msword", "application/vnd.ms-excel");

    private final DocumentRepository documentRepository;
    private final DocumentAccessLogRepository documentAccessLogRepository;
    private final DocumentStorageService documentStorageService;
    private final DocumentVersionRepository documentVersionRepository;
    /** Optional employees-module profile facts: enriches DocumentDTO.employeeName. */
    private EmployeeProfilePort employeeProfilePort;

    @Autowired(required = false)
    public void setEmployeeProfilePort(EmployeeProfilePort employeeProfilePort) {
        this.employeeProfilePort = employeeProfilePort;
    }

    public DocumentServiceImpl(DocumentRepository documentRepository,
                               DocumentAccessLogRepository documentAccessLogRepository,
                               DocumentStorageService documentStorageService,
                               DocumentVersionRepository documentVersionRepository) {
        this.documentRepository = documentRepository;
        this.documentAccessLogRepository = documentAccessLogRepository;
        this.documentStorageService = documentStorageService;
        this.documentVersionRepository = documentVersionRepository;
    }

    // ------------------------------------------------------------------
    // List
    // ------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public DocumentListResponse listDocuments(DocumentActorContext ctx, DocumentListQuery query) {
        String tenantId = requireTenant(ctx);
        int page = query == null || query.page() == null || query.page() < 1 ? 1 : query.page();
        int pageSize = query == null || query.pageSize() == null || query.pageSize() < 1 ? 24 : query.pageSize();
        if (pageSize > 100) {
            pageSize = 100;
        }
        String category = query == null ? null : trimToNull(query.category());
        String employeeId = query == null ? null : trimToNull(query.employeeId());
        String search = query == null ? null : trimToNull(query.search());
        String searchLower = search == null ? null : search.toLowerCase(Locale.ROOT);
        boolean expiringOnly = query != null && "1".equals(query.expiring());
        int expiringWindow = query == null || query.days() == null || query.days() < 1
                ? EXPIRING_WINDOW_DAYS : Math.min(query.days(), 365);
        String expiringThrough = com.workzenhr.platform.tenant.TenantDates.today(tenantId)
                .plusDays(expiringWindow).toString();

        Page<Document> result = documentRepository.findVisibleByFilters(
                tenantId,
                category,
                employeeId,
                searchLower,
                ctx.employeeId(),
                expiringOnly,
                hasPermission(ctx, "documents:write") || hasPermission(ctx, "employees:write")
                        || hasPermission(ctx, "org:write"),
                hasPermission(ctx, "payroll:read_all") || hasPermission(ctx, "employees:read_salary"),
                hasPermission(ctx, "attendance:read_all") || hasPermission(ctx, "leave:approve")
                        || hasPermission(ctx, "performance:read_all"),
                expiringThrough,
                PageRequest.of(page - 1, pageSize));

        java.util.Map<String, EmployeeProfilePort.EmployeeProfile> profiles = java.util.Map.of();
        if (employeeProfilePort != null && result != null && result.getContent() != null) {
            java.util.List<String> employeeIds = new ArrayList<>();
            for (Document document : result.getContent()) {
                if (document != null && document.getEmployeeId() != null) {
                    employeeIds.add(document.getEmployeeId());
                }
            }
            if (!employeeIds.isEmpty()) {
                try {
                    java.util.Map<String, EmployeeProfilePort.EmployeeProfile> found =
                            employeeProfilePort.profilesById(tenantId, employeeIds);
                    if (found != null) {
                        profiles = found;
                    }
                } catch (RuntimeException ignored) {
                    // Enrichment only: a failed lookup leaves employeeName null.
                }
            }
        }

        List<DocumentDTO> rows = new ArrayList<>();
        if (result != null && result.getContent() != null) {
            for (Document document : result.getContent()) {
                if (document != null) {
                    rows.add(toDTO(document, profiles));
                }
            }
        }
        long total = result == null ? 0 : result.getTotalElements();
        return new DocumentListResponse(rows, total, page, pageSize);
    }

    // ------------------------------------------------------------------
    // Upload
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public DocumentDTO uploadDocument(DocumentActorContext ctx, String fileName, String claimedMimeType,
                                      byte[] content, DocumentUploadInput fields) {
        String tenantId = requireTenant(ctx);
        if (fields == null) {
            throw new BusinessException("Document details are required.");
        }
        String name = fields.name() == null ? "" : fields.name().trim();
        if (name.isEmpty() || name.length() > 160) {
            throw new BusinessException("Document name must be between 1 and 160 characters.");
        }
        String category = fields.category() == null ? "" : fields.category().trim();
        if (!DocumentTaxonomy.contains(category)) {
            throw new BusinessException("Unsupported document category: " + fields.category());
        }
        String visibility = fields.visibility() == null || fields.visibility().isBlank()
                ? "HR" : fields.visibility().trim();
        if (!VISIBILITIES.contains(visibility)) {
            throw new BusinessException("Unsupported document visibility: " + fields.visibility());
        }
        String expiresAt = trimToNull(fields.expiresAt());
        if (expiresAt != null && !isCalendarDate(expiresAt)) {
            throw new BusinessException("Expected a valid YYYY-MM-DD date");
        }
        if (content == null || content.length == 0) {
            throw new BusinessException("Attach a file under the `file` field.");
        }
        if (content.length > MAX_BYTES) {
            throw new BusinessException("Documents are limited to 5 MB.");
        }

        String mimeType = resolveDocumentMime(content, claimedMimeType);
        if (mimeType == null) {
            throw new BusinessException("UNSUPPORTED_TYPE", 422,
                    "Supported types: PDF, PNG, JPG, TXT, DOC, DOCX, XLS, XLSX.");
        }

        String effectiveFileName = fileName == null || fileName.isBlank() ? name : fileName;
        String storagePath = documentStorageService.generateKey(tenantId, effectiveFileName);
        if (storagePath == null || storagePath.isBlank()) {
            // Defensive: an unconfigured/under-stubbed storage driver must not
            // persist a null path; build the TS key shape locally.
            storagePath = tenantId + "/" + UUID.randomUUID() + "-" + safeFileName(effectiveFileName);
        }

        documentStorageService.put(storagePath, content, mimeType);

        Document document = new Document();
        document.setTenantId(tenantId);
        document.setEmployeeId(trimToNull(fields.employeeId()));
        document.setName(name);
        document.setCategory(category);
        document.setStoragePath(storagePath);
        document.setSizeBytes(content.length);
        document.setMimeType(mimeType);
        document.setVisibility(visibility);
        document.setExpiresAt(expiresAt);
        document.setUploadedBy(firstNonBlank(ctx.actorEmail(), ctx.userId(), "unknown"));
        document.setCreatedAt(Instant.now());
        document.setCurrentVersion(1);

        Document saved;
        try {
            saved = documentRepository.save(document);
        } catch (RuntimeException e) {
            // DB write failed after the bytes landed: remove the orphaned object (TS).
            try {
                documentStorageService.delete(storagePath);
            } catch (RuntimeException cleanupFailure) {
                System.err.println("[documents] orphan cleanup failed: " + cleanupFailure.getMessage());
            }
            throw e;
        }
        if (saved != null) {
            document = saved;
        }

        // Version 1 is part of the chain from day one (issue #116): the
        // register row is a pointer, the version rows are the audit trail.
        try {
            DocumentVersion firstVersion = new DocumentVersion();
            firstVersion.setTenantId(tenantId);
            firstVersion.setDocumentId(document.getId());
            firstVersion.setVersionNumber(1);
            firstVersion.setName(document.getName());
            firstVersion.setStoragePath(document.getStoragePath());
            firstVersion.setSizeBytes(document.getSizeBytes());
            firstVersion.setMimeType(document.getMimeType());
            firstVersion.setUploadedBy(document.getUploadedBy());
            firstVersion.setNote("Initial upload");
            firstVersion.setCreatedAt(document.getCreatedAt());
            documentVersionRepository.save(firstVersion);
        } catch (RuntimeException e) {
            try {
                documentStorageService.delete(storagePath);
            } catch (RuntimeException cleanupFailure) {
                System.err.println("[documents] orphan cleanup failed: " + cleanupFailure.getMessage());
            }
            throw e;
        }

        EmployeeProfilePort.EmployeeProfile profile = employeeProfilePort == null
                || document.getEmployeeId() == null ? null
                : employeeProfilePort.profileById(tenantId, document.getEmployeeId()).orElse(null);
        return toDTO(document, profile);
    }

    // ------------------------------------------------------------------
    // Delete
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public void deleteDocument(DocumentActorContext ctx, String id) {
        String tenantId = requireTenant(ctx);
        Document document = findDocument(ctx, id);

        document.setDeletedAt(Instant.now());
        documentRepository.save(document);

        // Soft-delete makes the row unreachable; purge the stored bytes
        // best-effort (TS): a storage failure must not resurrect the row.
        try {
            documentStorageService.delete(document.getStoragePath());
        } catch (RuntimeException e) {
            System.err.println("[documents] storage purge after delete failed: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Download + access logs
    // ------------------------------------------------------------------

    @Override
    @Transactional
    public DocumentDownloadResult downloadDocument(DocumentActorContext ctx, String id, String ip) {
        String tenantId = requireTenant(ctx);
        Document document = findDocument(ctx, id);
        if (!canAccessDocument(ctx, document.getEmployeeId(), document.getVisibility())) {
            throw new BusinessException("FORBIDDEN", 403, "You do not have access to this document.");
        }

        // Fetch the stored bytes through the private-storage driver: proves the
        // object exists (TS STREAM path) before any signed URL is issued.
        StoredObject stored;
        try {
            stored = documentStorageService.get(document.getStoragePath());
        } catch (BusinessException e) {
            if (isNotFound(e)) {
                throw new BusinessException("FILE_MISSING", 404,
                        "The stored file could not be found. Contact support.");
            }
            throw e;
        }

        // Signed URLs only after the checks above pass. A signing (S3) driver
        // returns the presigned download URL; a non-signing driver (local) has
        // no URL to offer, so the caller streams the already-read bytes
        // instead — never a fake URL and never a 501 for a downloadable file.
        String downloadUrl;
        try {
            downloadUrl = documentStorageService.presignDownloadUrl(document.getStoragePath(), 300);
        } catch (BusinessException e) {
            if (!"STORAGE_NOT_CONFIGURED".equals(e.errorCode())) {
                throw e;
            }
            downloadUrl = null;
        }

        // Access trail (best-effort: a log failure must not block a lawful download).
        try {
            DocumentAccessLog accessLog = new DocumentAccessLog();
            accessLog.setTenantId(tenantId);
            accessLog.setDocumentId(document.getId());
            accessLog.setUserId(ctx.userId());
            accessLog.setActorEmail(ctx.actorEmail());
            accessLog.setAction("DOWNLOAD");
            accessLog.setIp(ip);
            accessLog.setCreatedAt(Instant.now());
            documentAccessLogRepository.save(accessLog);
        } catch (RuntimeException e) {
            System.err.println("[documents] access log write failed: " + e.getMessage());
        }

        long sizeBytes = stored != null ? stored.size()
                : (document.getSizeBytes() == null ? 0L : document.getSizeBytes().longValue());
        String filename = document.getName() == null ? "file"
                : document.getName().replaceAll("[^a-zA-Z0-9._-]", "_");
        return new DocumentDownloadResult(filename, document.getMimeType(), downloadUrl, sizeBytes,
                stored == null ? new byte[0] : stored.content());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DocumentAccessLogDTO> listDocumentAccessLogs(DocumentActorContext ctx, String id) {
        String tenantId = requireTenant(ctx);
        if (!hasPermission(ctx, "documents:write") && !hasPermission(ctx, "documents:read_all")) {
            throw new BusinessException("FORBIDDEN", 403,
                    "You need document management permission to view access logs.");
        }
        Document document = findDocument(ctx, id);
        if (!canAccessDocument(ctx, document.getEmployeeId(), document.getVisibility())) {
            throw new BusinessException("FORBIDDEN", 403, "You do not have access to this document.");
        }
        List<DocumentAccessLog> rows = documentAccessLogRepository
                .findByTenantIdAndDocumentIdOrderByCreatedAtDesc(tenantId, document.getId(), PageRequest.of(0, 50));
        List<DocumentAccessLogDTO> dtos = new ArrayList<>();
        if (rows != null) {
            for (DocumentAccessLog row : rows) {
                if (row != null) {
                    dtos.add(new DocumentAccessLogDTO(row.getId(), row.getUserId(), row.getAction(), row.getIp(),
                            row.getCreatedAt() == null ? null : row.getCreatedAt().toString(),
                            row.getActorEmail(), row.getDocumentVersionId()));
                }
            }
        }
        return dtos;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private Document findDocument(DocumentActorContext ctx, String id) {
        String tenantId = requireTenant(ctx);
        if (id == null || id.isBlank()) {
            throw new BusinessException("DOCUMENT_NOT_FOUND", 404, "Document not found.");
        }
        return documentRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("DOCUMENT_NOT_FOUND", 404, "Document not found."));
    }

    /** TS {@code canAccessDocument}: own documents first, then ALL/HR/PAYROLL/MANAGERS perm tiers. */
    static boolean canAccessDocument(DocumentActorContext ctx, String documentEmployeeId, String visibility) {
        if (documentEmployeeId != null && documentEmployeeId.equals(ctx == null ? null : ctx.employeeId())) {
            return true;
        }
        if (visibility == null) {
            return false;
        }
        switch (visibility) {
            case "ALL":
                return true;
            case "HR":
                return hasPermission(ctx, "documents:write") || hasPermission(ctx, "employees:write")
                        || hasPermission(ctx, "org:write");
            case "PAYROLL":
                return hasPermission(ctx, "payroll:read_all") || hasPermission(ctx, "employees:read_salary");
            case "MANAGERS":
                return hasPermission(ctx, "attendance:read_all") || hasPermission(ctx, "leave:approve")
                        || hasPermission(ctx, "performance:read_all");
            default:
                return false;
        }
    }

    /** TS {@code hasPerm}: exact permission or the {@code *} wildcard. */
    static boolean hasPermission(DocumentActorContext ctx, String permission) {
        return ctx != null && ctx.permissions() != null
                && (ctx.permissions().contains("*") || ctx.permissions().contains(permission));
    }

    /**
     * TS {@code resolveDocumentMime} (media-sniff): magic bytes win; the claimed
     * type is honoured only for ZIP/OLE office containers and verifiable text.
     */
    static String resolveDocumentMime(byte[] buf, String claimedType) {
        String sniffed = sniffMime(buf);
        if (sniffed != null) {
            return sniffed;
        }
        String claimed = claimedType == null ? "" : claimedType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (isZipContainer(buf)) {
            return ZIP_OFFICE.contains(claimed) ? claimed : null;
        }
        if (isOleContainer(buf)) {
            return OLE_OFFICE.contains(claimed) ? claimed : null;
        }
        if (claimed.equals("text/plain") && isPlausibleText(buf)) {
            return "text/plain";
        }
        return null;
    }

    private static String sniffMime(byte[] buf) {
        if (buf.length >= 5 && new String(buf, 0, 5, StandardCharsets.ISO_8859_1).equals("%PDF-")) {
            return "application/pdf";
        }
        if (buf.length >= 8 && (buf[0] & 0xFF) == 0x89 && buf[1] == 0x50 && buf[2] == 0x4E && buf[3] == 0x47) {
            return "image/png";
        }
        if (buf.length >= 3 && (buf[0] & 0xFF) == 0xFF && (buf[1] & 0xFF) == 0xD8 && (buf[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    private static boolean isZipContainer(byte[] buf) {
        return buf.length >= 4 && buf[0] == 0x50 && buf[1] == 0x4B && buf[2] == 0x03 && buf[3] == 0x04;
    }

    private static boolean isOleContainer(byte[] buf) {
        if (buf.length < 8) {
            return false;
        }
        int[] signature = {0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1};
        for (int i = 0; i < signature.length; i++) {
            if ((buf[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    /** TS {@code isPlausibleText}: strict UTF-8, no NUL/C0 controls (except tab/LF/CR) or DEL, no markup start. */
    static boolean isPlausibleText(byte[] buf) {
        String text;
        try {
            CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            text = decoder.decode(ByteBuffer.wrap(buf)).toString();
        } catch (CharacterCodingException e) {
            return false;
        }
        if (text.indexOf('\u0000') >= 0) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0x7F) {
                return false;
            }
        }
        String stripped = text.startsWith("\uFEFF") ? text.substring(1) : text;
        int start = 0;
        while (start < stripped.length() && Character.isWhitespace(stripped.charAt(start))) {
            start++;
        }
        stripped = stripped.substring(start);
        return !stripped.startsWith("<");
    }

    /** TS {@code isCalendarDate}: strict YYYY-MM-DD that is a real calendar date. */
    static boolean isCalendarDate(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return false;
        }
        try {
            LocalDate.parse(value);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean isNotFound(BusinessException e) {
        if ("NOT_FOUND".equals(e.errorCode()) || "STORAGE_NOT_FOUND".equals(e.errorCode())) {
            return true;
        }
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        return message.contains("not found");
    }

    private static String safeFileName(String fileName) {
        String safe = fileName == null ? "" : fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (safe.isBlank() || safe.equals(".") || safe.equals("..")) {
            return "file";
        }
        return safe.length() > 80 ? safe.substring(safe.length() - 80) : safe;
    }

    static String requireTenant(DocumentActorContext ctx) {
        if (ctx == null || ctx.tenantId() == null || ctx.tenantId().isBlank()) {
            throw new BusinessException("Tenant context is required.");
        }
        return ctx.tenantId();
    }

    static DocumentDTO toDTO(Document document) {
        return toDTO(document, (EmployeeProfilePort.EmployeeProfile) null);
    }

    private static DocumentDTO toDTO(Document document,
                                     java.util.Map<String, EmployeeProfilePort.EmployeeProfile> profiles) {
        EmployeeProfilePort.EmployeeProfile profile = document == null || document.getEmployeeId() == null
                || profiles == null ? null : profiles.get(document.getEmployeeId());
        return toDTO(document, profile);
    }

    static DocumentDTO toDTO(Document document, EmployeeProfilePort.EmployeeProfile profile) {
        return new DocumentDTO(
                document.getId(),
                document.getName(),
                document.getCategory(),
                document.getEmployeeId(),
                profile == null || profile.displayName() == null || profile.displayName().isBlank()
                        ? null : profile.displayName(),
                document.getSizeBytes() == null ? null : document.getSizeBytes().longValue(),
                document.getMimeType(),
                document.getVisibility(),
                document.getExpiresAt(),
                document.getUploadedBy(),
                document.getCreatedAt() == null ? null : document.getCreatedAt().toString());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
