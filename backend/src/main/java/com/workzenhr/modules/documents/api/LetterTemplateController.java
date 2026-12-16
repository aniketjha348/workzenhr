package com.workzenhr.modules.documents.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.documents.application.LetterActorContext;
import com.workzenhr.modules.documents.application.LetterTemplateCreateInput;
import com.workzenhr.modules.documents.application.LetterTemplateDTO;
import com.workzenhr.modules.documents.application.LetterTemplateListResponse;
import com.workzenhr.modules.documents.application.LetterTemplatePatchInput;
import com.workzenhr.modules.documents.application.LetterTemplateService;
import com.workzenhr.platform.tenant.TenantProfile;
import com.workzenhr.platform.tenant.TenantProfilePort;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Letter-template routes:
 * <pre>
 * GET    /api/v1/tenant/letters/templates
 * POST   /api/v1/tenant/letters/templates            (perm letters:manage; 201)
 * PATCH  /api/v1/tenant/letters/templates/{id}       (perm letters:manage)
 * DELETE /api/v1/tenant/letters/templates/{id}       (perm letters:manage)
 * </pre>
 * Actor context comes from the authenticated session; template mutations
 * additionally require {@code letters:manage} (enforced here and again in
 * the service — audit C-1).
 */
@RestController
@RequestMapping("/api/v1/tenant/letters/templates")
public class LetterTemplateController {

    private static final String MANAGE = "letters:manage";

    private final LetterTemplateService letterTemplateService;
    private final CurrentUserProvider currentUserProvider;
    private final TenantProfilePort tenantProfilePort;

    public LetterTemplateController(LetterTemplateService letterTemplateService, CurrentUserProvider currentUserProvider, TenantProfilePort tenantProfilePort) {
        this.letterTemplateService = letterTemplateService;
        this.currentUserProvider = currentUserProvider;
        this.tenantProfilePort = tenantProfilePort;
    }

    /** GET — any workspace member; without letters:manage only active templates are visible. */
    @GetMapping
    public ApiResponse<LetterTemplateListResponse> list() {

        LetterActorContext ctx = context();
        return ApiResponse.ok(new LetterTemplateListResponse(letterTemplateService.listLetterTemplates(ctx)));
    }

    /** POST (perm letters:manage; 201). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LetterTemplateDTO> create(
            @RequestBody LetterTemplateCreateInput input) {

        LetterActorContext ctx = context(MANAGE);
        return ApiResponse.ok(letterTemplateService.createLetterTemplate(ctx, input));
    }

    /** PATCH (perm letters:manage). */
    @PatchMapping("/{id}")
    public ApiResponse<LetterTemplateDTO> patch(
            @PathVariable String id,
            @RequestBody LetterTemplatePatchInput input) {

        LetterActorContext ctx = context(MANAGE);
        return ApiResponse.ok(letterTemplateService.patchLetterTemplate(ctx, id, input));
    }

    /** DELETE (perm letters:manage) — refused while requests reference the template. */
    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(
            @PathVariable String id) {

        LetterActorContext ctx = context(MANAGE);
        letterTemplateService.deleteLetterTemplate(ctx, id);
        return ApiResponse.ok(true);
    }

    private LetterActorContext context() {
        return contextFor(currentUserProvider.requireTenantUser());
    }

    private LetterActorContext context(String requiredPermission) {
        return contextFor(currentUserProvider.requireTenantUser(requiredPermission));
    }

    private LetterActorContext contextFor(CurrentUser actor) {
        String tenantName = tenantProfilePort.findById(actor.tenantId())
                .map(TenantProfile::name)
                .orElse(null);
        return new LetterActorContext(
                actor.tenantId(), actor.email(), actor.role(), tenantName,
                actor.permissions() == null ? java.util.List.of() : actor.permissions(),
                actor.employeeId() == null || actor.employeeId().isBlank() ? null : actor.employeeId());
    }

    private static List<String> parsePermissions(String permissions) {
        if (permissions == null || permissions.isBlank()) {
            return List.of();
        }
        return Arrays.stream(permissions.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
