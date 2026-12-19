package com.workzenhr.modules.expenses.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.expenses.application.ExpenseActorContext;
import com.workzenhr.modules.expenses.application.ExpenseClaimResponse;
import com.workzenhr.modules.expenses.application.ExpenseClaimService;
import com.workzenhr.modules.expenses.application.ExpenseReceiptDownload;
import com.workzenhr.modules.expenses.application.ExpenseReceiptService;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Receipt capture and inline viewing for expense claims (issue #115).
 *
 * <pre>
 * POST /api/v1/tenant/expenses/{id}/receipt   expenses:request (owner, editable claim)
 * GET  /api/v1/tenant/expenses/{id}/receipt   claim read rules (owner / read_all / approver)
 * </pre>
 *
 * <p>Uploads are 5 MB max and only PDF/PNG/JPEG/WebP bytes are accepted (the
 * service sniffs the magic bytes). The GET response is {@code inline} with
 * {@code nosniff} and a private no-store cache so approvers and finance can
 * view the receipt without downloading it.
 */
@RestController
@RequestMapping("/api/v1/tenant/expenses")
public class ExpenseReceiptController {

    private final ExpenseReceiptService expenseReceiptService;
    private final ExpenseClaimService expenseClaimService;
    private final CurrentUserProvider currentUserProvider;

    public ExpenseReceiptController(ExpenseReceiptService expenseReceiptService,
                                    ExpenseClaimService expenseClaimService,
                                    CurrentUserProvider currentUserProvider) {
        this.expenseReceiptService = expenseReceiptService;
        this.expenseClaimService = expenseClaimService;
        this.currentUserProvider = currentUserProvider;
    }

    /** POST /api/v1/tenant/expenses/{id}/receipt — attach or replace the receipt. */
    @PostMapping(value = "/{id}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ExpenseClaimResponse> uploadReceipt(
            @PathVariable String id,
            @RequestPart("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Attach a receipt file under the `file` field.");
        }
        if (file.getSize() > 5L * 1024 * 1024) {
            throw new BusinessException("Receipts are limited to 5 MB.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException("Could not read the uploaded receipt.");
        }
        ExpenseActorContext ctx = ExpenseClaimController.context(
                currentUserProvider.requireTenantUser("expenses:request"));
        expenseReceiptService.attachReceipt(ctx, id, file.getOriginalFilename(), content);
        return ApiResponse.ok(new ExpenseClaimResponse(expenseClaimService.getExpenseClaim(ctx, id)));
    }

    /** GET /api/v1/tenant/expenses/{id}/receipt — inline receipt view. */
    @GetMapping("/{id}/receipt")
    public ResponseEntity<byte[]> downloadReceipt(@PathVariable String id) {
        ExpenseActorContext ctx = ExpenseClaimController.context(currentUserProvider.requireTenantUser());
        ExpenseReceiptDownload result = expenseReceiptService.downloadReceipt(ctx, id);
        MediaType contentType;
        try {
            contentType = MediaType.parseMediaType(result.mimeType());
        } catch (RuntimeException ex) {
            contentType = MediaType.APPLICATION_OCTET_STREAM;
        }
        String disposition = ContentDisposition.inline()
                .filename(result.fileName(), StandardCharsets.UTF_8)
                .build()
                .toString();
        return ResponseEntity.ok()
                .contentType(contentType)
                .contentLength(result.content().length)
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .header("X-Content-Type-Options", "nosniff")
                .body(result.content());
    }
}
