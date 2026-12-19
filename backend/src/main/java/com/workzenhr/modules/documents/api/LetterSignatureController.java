package com.workzenhr.modules.documents.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.documents.application.DocumentActorContext;
import com.workzenhr.modules.documents.application.DocumentSignatureRequestDTO;
import com.workzenhr.modules.documents.application.DocumentSignatureService;
import com.workzenhr.modules.documents.application.LetterSignatureRequestInput;
import com.workzenhr.modules.documents.application.SignatureRequestCreateInput;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Letter-scoped signature entry points (issue #116):
 * <pre>
 * GET  /api/v1/tenant/letters/requests/{id}/signature
 * POST /api/v1/tenant/letters/requests/{id}/signature
 * </pre>
 * State transitions (sign/decline/void) and the signed-PDF return use the
 * generic {@code /documents/signature-requests/{sid}} endpoints so there is
 * one state machine. The service enforces {@code letters:manage} for sending.
 */
@RestController
@RequestMapping("/api/v1/tenant/letters/requests")
public class LetterSignatureController {

    private final CurrentUserProvider currentUserProvider;
    private final DocumentSignatureService signatureService;

    public LetterSignatureController(CurrentUserProvider currentUserProvider,
                                     DocumentSignatureService signatureService) {
        this.currentUserProvider = currentUserProvider;
        this.signatureService = signatureService;
    }

    /** GET /{id}/signature — latest envelope or null when none was sent. */
    @GetMapping("/{id}/signature")
    public ApiResponse<DocumentSignatureRequestDTO> get(@PathVariable String id) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(signatureService.getLetterSignature(ctx, id));
    }

    /** POST /{id}/signature (perm letters:manage) — send the letter for signature. */
    @PostMapping("/{id}/signature")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentSignatureRequestDTO> send(
            @PathVariable String id, @RequestBody LetterSignatureRequestInput input) {
        DocumentActorContext ctx = context(currentUserProvider.requireTenantUser());
        return ApiResponse.ok(signatureService.createSignatureRequest(ctx,
                new SignatureRequestCreateInput("LETTER_REQUEST", id, null,
                        input == null ? null : input.message(),
                        input == null ? List.of() : input.signers())));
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
