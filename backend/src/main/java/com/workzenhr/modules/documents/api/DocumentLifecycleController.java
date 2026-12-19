package com.workzenhr.modules.documents.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.documents.application.DocumentAccessTrailPageResponse;
import com.workzenhr.modules.documents.application.DocumentAccessTrailQuery;
import com.workzenhr.modules.documents.application.DocumentAccessTrailService;
import com.workzenhr.modules.documents.application.DocumentActorContext;
import com.workzenhr.modules.documents.application.DocumentCategoryDTO;
import com.workzenhr.modules.documents.application.DocumentDTO;
import com.workzenhr.modules.documents.application.DocumentDownloadResult;
import com.workzenhr.modules.documents.application.DocumentExpiryReminderRequest;
import com.workzenhr.modules.documents.application.DocumentExpiryReminderResult;
import com.workzenhr.modules.documents.application.DocumentExpiryService;
import com.workzenhr.modules.documents.application.DocumentExpirySummaryDTO;
import com.workzenhr.modules.documents.application.DocumentSignatureRequestDTO;
import com.workzenhr.modules.documents.application.DocumentSignatureService;
import com.workzenhr.modules.documents.application.DocumentTaxonomy;
import com.workzenhr.modules.documents.application.DocumentVersionDTO;
import com.workzenhr.modules.documents.application.DocumentVersionService;
import com.workzenhr.modules.documents.application.EmployeeDocumentVaultDTO;
import com.workzenhr.modules.documents.application.EmployeeDocumentVaultService;
import com.workzenhr.modules.documents.application.SignatureRequestActionInput;
import com.workzenhr.modules.documents.application.SignatureRequestCreateInput;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Document lifecycle routes added for issue #116 on top of
 * {@link DocumentController}:
 * <pre>
 * GET    /api/v1/tenant/documents/categories
 * POST   /api/v1/tenant/documents/{id}/versions          (multipart)
 * GET    /api/v1/tenant/documents/{id}/versions
 * GET    /api/v1/tenant/documents/{id}/versions/{vid}/download
 * GET    /api/v1/tenant/documents/expiring
 * POST   /api/v1/tenant/documents/expiry-reminders
 * GET    /api/v1/tenant/documents/access-logs
 * GET    /api/v1/tenant/documents/mine
 * POST   /api/v1/tenant/documents/signature-requests
 * GET    /api/v1/tenant/documents/signature-requests
 * GET    /api/v1/tenant/documents/signature-requests/{sid}
 * PATCH  /api/v1/tenant/documents/signature-requests/{sid}
 * POST   /api/v1/tenant/documents/signature-requests/{sid}/signed-copy (multipart)
 * </pre>
 * Identity and permissions come from the session; subject-specific signature
 * permissions are enforced in the service.
 */
@RestController
@RequestMapping("/api/v1/tenant/documents")
public class DocumentLifecycleController {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final String WRITE = "documents:write";

    private final CurrentUserProvider currentUserProvider;
    private final DocumentVersionService versionService;
    private final DocumentExpiryService expiryService;
    private final DocumentAccessTrailService accessTrailService;
    private final DocumentSignatureService signatureService;
    private final EmployeeDocumentVaultService vaultService;

    public DocumentLifecycleController(CurrentUserProvider currentUserProvider,
                                       DocumentVersionService versionService,
                                       DocumentExpiryService expiryService,
                                       DocumentAccessTrailService accessTrailService,
                                       DocumentSignatureService signatureService,
                                       EmployeeDocumentVaultService vaultService) {
        this.currentUserProvider = currentUserProvider;
        this.versionService = versionService;
        this.expiryService = expiryService;
        this.accessTrailService = accessTrailService;
        this.signatureService = signatureService;
        this.vaultService = vaultService;
    }

    /** GET /categories — the taxonomy the upload picker uses (retention windows included). */
    @GetMapping("/categories")
    public ApiResponse<List<DocumentCategoryDTO>> categories() {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(DocumentTaxonomy.categories());
    }

    /** POST /{id}/versions (perm documents:write) — supersede with a new version. */
    @PostMapping(value = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentVersionDTO> uploadVersion(
            @PathVariable String id,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "note", required = false) String note) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser(WRITE));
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
        return ApiResponse.ok(versionService.uploadNewVersion(
                ctx, id, file.getOriginalFilename(), file.getContentType(), content, note));
    }

    /** GET /{id}/versions — newest first. */
    @GetMapping("/{id}/versions")
    public ApiResponse<List<DocumentVersionDTO>> versions(@PathVariable String id) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(versionService.listVersions(ctx, id));
    }

    /** GET /{id}/versions/{versionId}/download — any preserved version. */
    @GetMapping("/{id}/versions/{versionId}/download")
    public ResponseEntity<byte[]> downloadVersion(
            HttpServletRequest request, @PathVariable String id, @PathVariable String versionId) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        String remote = request == null ? null : request.getRemoteAddr();
        String ip = remote == null || remote.isBlank() ? "unknown" : remote;
        DocumentDownloadResult result = versionService.downloadVersion(ctx, id, versionId, ip);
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
                .header(HttpHeaders.CONTENT_DISPOSITION, DocumentController.attachmentDisposition(result.filename()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .body(result.bytes());
    }

    /** GET /expiring?days=60 — bucketed expiry worklist for HR. */
    @GetMapping("/expiring")
    public ApiResponse<DocumentExpirySummaryDTO> expiring(
            @RequestParam(value = "days", required = false) Integer days) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(expiryService.summary(ctx, days));
    }

    /** POST /expiry-reminders (perm documents:write) — in-app reminders to linked employees. */
    @PostMapping("/expiry-reminders")
    public ApiResponse<DocumentExpiryReminderResult> remind(
            @RequestBody(required = false) DocumentExpiryReminderRequest request) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser(WRITE));
        return ApiResponse.ok(expiryService.sendReminders(ctx, request));
    }

    /** GET /access-logs — tenant-wide "who viewed what" (documents:write/read_all). */
    @GetMapping("/access-logs")
    public ApiResponse<DocumentAccessTrailPageResponse> accessLogs(
            @RequestParam(value = "documentId", required = false) String documentId,
            @RequestParam(value = "action", required = false) String action,
            @RequestParam(value = "actor", required = false) String actor,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(accessTrailService.search(ctx,
                new DocumentAccessTrailQuery(documentId, action, actor, page, pageSize)));
    }

    /** GET /mine — ESS vault: own documents, letters and signature envelopes. */
    @GetMapping("/mine")
    public ApiResponse<EmployeeDocumentVaultDTO> mine() {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(vaultService.vault(ctx));
    }

    /** POST /signature-requests — send a document, letter or offer for signature. */
    @PostMapping("/signature-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentSignatureRequestDTO> createSignatureRequest(
            @RequestBody SignatureRequestCreateInput input) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(signatureService.createSignatureRequest(ctx, input));
    }

    /** GET /signature-requests?subjectType=&subjectId= — envelopes for one subject. */
    @GetMapping("/signature-requests")
    public ApiResponse<List<DocumentSignatureRequestDTO>> signatureRequests(
            @RequestParam("subjectType") String subjectType,
            @RequestParam("subjectId") String subjectId) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(signatureService.listSignatureRequests(ctx, subjectType, subjectId));
    }

    /** GET /signature-requests/{sid}. */
    @GetMapping("/signature-requests/{sid}")
    public ApiResponse<DocumentSignatureRequestDTO> signatureRequest(@PathVariable String sid) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(signatureService.getSignatureRequest(ctx, sid));
    }

    /** PATCH /signature-requests/{sid} — SIGN / DECLINE / VOID. */
    @PatchMapping("/signature-requests/{sid}")
    public ApiResponse<DocumentSignatureRequestDTO> updateSignatureRequest(
            @PathVariable String sid, @RequestBody SignatureRequestActionInput input) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(signatureService.updateSignatureRequest(ctx, sid, input));
    }

    /** POST /signature-requests/{sid}/signed-copy (multipart) — returned signed PDF. */
    @PostMapping(value = "/signature-requests/{sid}/signed-copy", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentDTO> signedCopy(
            @PathVariable String sid, @RequestPart("file") MultipartFile file) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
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
        return ApiResponse.ok(signatureService.attachSignedCopy(
                ctx, sid, file.getOriginalFilename(), file.getContentType(), content));
    }

    private static DocumentActorContext context(CurrentUser user) {
        return new DocumentActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.permissions() == null ? List.of() : user.permissions(),
                user.employeeId() == null || user.employeeId().isBlank() ? null : user.employeeId());
    }
}
