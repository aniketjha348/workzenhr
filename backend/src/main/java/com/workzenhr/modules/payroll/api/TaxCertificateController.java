package com.workzenhr.modules.payroll.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.common.ErrorCodes;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.payroll.application.TaxCertificateAuthenticateRequest;
import com.workzenhr.modules.payroll.application.TaxCertificateDownloadResult;
import com.workzenhr.modules.payroll.application.TaxCertificateResponse;
import com.workzenhr.modules.payroll.application.TaxCertificateService;
import java.io.IOException;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Form-16 style tax certificates. Register reads need payroll:read_all; import,
 * authenticate, publish and withdraw need payroll:process. The "mine" and
 * download endpoints use the session employee link, so a forged X-Employee-Id
 * can no longer fetch another employee certificate.
 *
 * <p>Task 12 (audit §7b C4/C5): import is the multipart upload the frontend
 * always sent ({@code file} + form fields; previously the endpoint bound a
 * metadata-only JSON body and stored no bytes), and download streams the
 * stored PDF bytes with the DocumentController header set instead of
 * returning the raw storage path in a JSON envelope. Download scope is
 * computed here like PayslipController: {@code payroll:read_all}/{@code *}
 * holders pass the workspace scope ({@code null} — any employee, any
 * status, Q1); everyone else is bound to their session employee
 * ({@code PUBLISHED} own certificates only).
 */
@RestController
@RequestMapping("/api/v1/tenant/payroll/tax-certificates")
public class TaxCertificateController {

    private static final long MAX_BYTES = 5L * 1024 * 1024;

    private final TaxCertificateService taxCertificateService;
    private final CurrentUserProvider currentUserProvider;

    public TaxCertificateController(TaxCertificateService taxCertificateService,
                                    CurrentUserProvider currentUserProvider) {
        this.taxCertificateService = taxCertificateService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<TaxCertificateResponse>> listTaxCertificates(
            @RequestParam(required = false) String financialYear,
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String status) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:read_all");
        return ApiResponse.ok(taxCertificateService.listTaxCertificates(
                actor.tenantId(), financialYear, employeeId, status));
    }

    /**
     * POST /api/v1/tenant/payroll/tax-certificates (multipart;
     * {@code payroll:process}) — the official TRACES PDF plus form fields.
     * The gate runs FIRST, before any file bytes are read; an empty file or
     * a file over 5 MB is a 400 before the service is called (the service
     * additionally sniffs the PDF magic — the claimed type is never trusted).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<TaxCertificateResponse> importTaxCertificate(
            @RequestPart("file") MultipartFile file,
            @RequestParam("employeeId") String employeeId,
            @RequestParam("financialYear") String financialYear,
            @RequestParam(value = "isDuplicate", required = false) Boolean isDuplicate,
            @RequestParam(value = "annexureIByThisEmployer", required = false)
                    Boolean annexureIByThisEmployer,
            @RequestParam(value = "supersedesId", required = false) String supersedesId) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Attach a certificate file under the `file` field.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Tax certificates are limited to 5 MB.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(ErrorCodes.VALIDATION_FAILED, 400,
                    "Could not read the uploaded file.");
        }
        return ApiResponse.ok(taxCertificateService.importTaxCertificate(
                actor.tenantId(), actor.email(), employeeId, financialYear, isDuplicate,
                annexureIByThisEmployer, supersedesId, file.getOriginalFilename(), content));
    }

    @GetMapping("/mine")
    public ApiResponse<List<TaxCertificateResponse>> listMyTaxCertificates() {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        return ApiResponse.ok(taxCertificateService.listMyTaxCertificates(
                actor.tenantId(), actor.employeeId()));
    }

    @PostMapping("/{id}/authenticate")
    public ApiResponse<TaxCertificateResponse> authenticateTaxCertificate(
            @PathVariable String id,
            @RequestBody TaxCertificateAuthenticateRequest request) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxCertificateService.authenticateTaxCertificate(
                actor.tenantId(), actor.email(), id, request));
    }

    @PostMapping("/{id}/publish")
    public ApiResponse<TaxCertificateResponse> publishTaxCertificate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxCertificateService.publishTaxCertificate(
                actor.tenantId(), actor.email(), id));
    }

    @PostMapping("/{id}/withdraw")
    public ApiResponse<TaxCertificateResponse> withdrawTaxCertificate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser("payroll:process");
        return ApiResponse.ok(taxCertificateService.withdrawTaxCertificate(
                actor.tenantId(), actor.email(), id));
    }

    /**
     * GET /{id}/download — streams the stored PDF bytes with the
     * DocumentController header set (content type from the certificate row,
     * {@code Cache-Control: private, no-store}, attachment disposition with
     * a sanitized file name, {@code nosniff}, {@code CSP: sandbox}).
     */
    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> downloadTaxCertificate(@PathVariable String id) {
        CurrentUser actor = currentUserProvider.requireTenantUser();
        TaxCertificateDownloadResult result = taxCertificateService.downloadTaxCertificate(
                actor.tenantId(), effectiveSingleEmployee(actor), id);

        MediaType contentType = parseMediaTypeOrFallback(result.mimeType());
        byte[] bytes = result.bytes() == null ? new byte[0] : result.bytes();
        return ResponseEntity.ok()
                .contentType(contentType)
                .contentLength(bytes.length)
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + sanitizeFileName(result.fileName()) + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox")
                .body(bytes);
    }

    private static MediaType parseMediaTypeOrFallback(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(mimeType);
        } catch (RuntimeException e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    /** Disposition file name: every char outside [a-zA-Z0-9._-] becomes {@code _}; blank falls back. */
    private static String sanitizeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "certificate.pdf";
        }
        String sanitized = fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (sanitized.isBlank() || sanitized.equals(".") || sanitized.equals("..")) {
            return "certificate.pdf";
        }
        return sanitized;
    }

    /** Single-certificate scope: privileged = any ({@code null}), else session employee (PayslipController pattern). */
    private String effectiveSingleEmployee(CurrentUser actor) {
        return holdsReadAll(actor) ? null : sessionEmployeeId(actor);
    }

    /** Session employee id, delegating to requireEmployeeId() (standard error) when unlinked. */
    private String sessionEmployeeId(CurrentUser actor) {
        String linked = linkedEmployeeId(actor);
        return linked != null ? linked : currentUserProvider.requireEmployeeId();
    }

    private static String linkedEmployeeId(CurrentUser actor) {
        String employeeId = actor.employeeId();
        return employeeId != null && !employeeId.isBlank() ? employeeId : null;
    }

    /** Non-requiring permission check (mirrors PayslipController.holdsReadAll): "*" holds everything. */
    private static boolean holdsReadAll(CurrentUser actor) {
        List<String> permissions = actor.permissions() == null ? List.of() : actor.permissions();
        return permissions.contains("*") || permissions.contains("payroll:read_all");
    }
}
