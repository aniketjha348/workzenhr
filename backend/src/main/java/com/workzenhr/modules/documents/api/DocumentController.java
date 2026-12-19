package com.workzenhr.modules.documents.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.documents.application.DocumentAccessLogListResponse;
import com.workzenhr.modules.documents.application.DocumentActorContext;
import com.workzenhr.modules.documents.application.DocumentDTO;
import com.workzenhr.modules.documents.application.DocumentDownloadResult;
import com.workzenhr.modules.documents.application.DocumentListQuery;
import com.workzenhr.modules.documents.application.DocumentListResponse;
import com.workzenhr.modules.documents.application.DocumentService;
import com.workzenhr.modules.documents.application.DocumentUploadInput;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Documents routes from {@code src/app/api/v1/tenant/documents/**} (thin
 * stubs re-exporting {@code modules/documents/api/documents/**}):
 * <pre>
 * GET    /api/v1/tenant/documents
 * POST   /api/v1/tenant/documents            (multipart, 201)
 * DELETE /api/v1/tenant/documents/{id}
 * GET    /api/v1/tenant/documents/{id}/download
 * GET    /api/v1/tenant/documents/{id}/access-logs
 * </pre>
 *
 * <p>Tenant, actor, role, permissions and the linked employee all come from
 * the authenticated session (master prompt §5.1/§8): the {@code X-*} identity
 * headers are no longer read, so neither the tenant nor the permission set can
 * be supplied by the caller. Uploads and deletes additionally require
 * {@code documents:write}; list/download/access-log authorization stays in the
 * service, which applies document visibility rules to the session identity.
 */
@RestController
@RequestMapping("/api/v1/tenant/documents")
public class DocumentController {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final String WRITE = "documents:write";

    private final DocumentService documentService;
    private final CurrentUserProvider currentUserProvider;

    public DocumentController(DocumentService documentService,
                              CurrentUserProvider currentUserProvider) {
        this.documentService = documentService;
        this.currentUserProvider = currentUserProvider;
    }

    /** GET /api/v1/tenant/documents — visibility-filtered, paginated register. */
    @GetMapping
    public ApiResponse<DocumentListResponse> list(
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "employeeId", required = false) String employeeIdFilter,
            @RequestParam(value = "expiring", required = false) String expiring,
            @RequestParam(value = "days", required = false) Integer days,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {

        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        DocumentListQuery query = new DocumentListQuery(category, employeeIdFilter, expiring, search, page, pageSize, days);
        return ApiResponse.ok(documentService.listDocuments(ctx, query));
    }

    /**
     * POST /api/v1/tenant/documents (perm documents:write; 201) — multipart
     * upload. The 5 MB cap and real media-type verification happen in the
     * service/storage layer (TS route caps at 5 MB; the claimed
     * {@code file.type} is never trusted — see media-sniff rules).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentDTO> upload(
            @RequestPart("file") MultipartFile file,
            @RequestParam("name") String name,
            @RequestParam("category") String category,
            @RequestParam(value = "employeeId", required = false) String linkedEmployeeId,
            @RequestParam(value = "visibility", required = false, defaultValue = "HR") String visibility,
            @RequestParam(value = "expiresAt", required = false) String expiresAt) {

        if (file == null || file.isEmpty()) {
            throw new BusinessException("Attach a file under the `file` field.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException("Documents are limited to 5 MB.");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException("Could not read the uploaded file.");
        }

        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser(WRITE));
        DocumentUploadInput fields = new DocumentUploadInput(
                name,
                category,
                isBlank(linkedEmployeeId) ? null : linkedEmployeeId,
                visibility,
                isBlank(expiresAt) ? null : expiresAt);
        DocumentDTO document = documentService.uploadDocument(
                ctx, file.getOriginalFilename(), file.getContentType(), content, fields);
        return ApiResponse.ok(document);
    }

    /** DELETE /api/v1/tenant/documents/{id} (perm documents:write) — soft delete + storage purge. */
    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@PathVariable String id) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser(WRITE));
        documentService.deleteDocument(ctx, id);
        return ApiResponse.ok(true);
    }

    /**
     * GET /api/v1/tenant/documents/{id}/download — visibility-checked
     * download with an access-log trail (TS parity).
     * <p>
     * Signs-only storage (S3) answers with a {@code 302} to its presigned URL;
     * otherwise the bytes already read and verified by the service are streamed
     * with {@code Content-Disposition: attachment}, {@code nosniff},
     * {@code CSP: sandbox} and {@code Cache-Control: private, no-store},
     * matching the TS stream path.
     */
    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> download(HttpServletRequest request, @PathVariable String id) {

        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        // Access-log IP from the container-resolved remote addr only (T6
        // filters' rationale): with native forward-headers the container
        // resolves the real client behind a trusted proxy, while a direct
        // client cannot spoof it via X-Forwarded-For.
        String remote = request == null ? null : request.getRemoteAddr();
        String ip = remote == null || remote.isBlank() ? "unknown" : remote;
        DocumentDownloadResult result = documentService.downloadDocument(ctx, id, ip);

        if (result.downloadUrl() != null && !result.downloadUrl().isBlank()) {
            return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(result.downloadUrl())).build();
        }

        MediaType contentType = result.mimeType() == null || result.mimeType().isBlank()
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(result.mimeType());
        return ResponseEntity.ok()
                .contentType(contentType)
                .contentLength(result.bytes().length)
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, attachmentDisposition(result.filename()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .body(result.bytes());
    }

    /** GET /api/v1/tenant/documents/{id}/access-logs — latest 50 trail rows (management perm + visibility). */
    @GetMapping("/{id}/access-logs")
    public ApiResponse<DocumentAccessLogListResponse> accessLogs(@PathVariable String id) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(new DocumentAccessLogListResponse(documentService.listDocumentAccessLogs(ctx, id)));
    }

    private static DocumentActorContext context(CurrentUser user) {
        return new DocumentActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.permissions() == null ? java.util.List.of() : user.permissions(),
                blankToNull(user.employeeId()));
    }

    /**
     * RFC 6266/5987-safe attachment header: strips CR/LF/control characters
     * (header injection), falls back to a generic name, and lets Spring quote
     * backslashes/quotes and emit a UTF-8 {@code filename*} parameter.
     */
    static String attachmentDisposition(String filename) {
        String safe = filename == null ? "" : filename.replaceAll("[\\p{Cntrl}]", "").trim();
        if (safe.isEmpty()) {
            safe = "document";
        }
        return ContentDisposition.attachment()
                .filename(safe, StandardCharsets.UTF_8)
                .build()
                .toString();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value;
    }
}
