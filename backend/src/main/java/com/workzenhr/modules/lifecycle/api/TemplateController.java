package com.workzenhr.modules.lifecycle.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.lifecycle.application.LifecycleActorContext;
import com.workzenhr.modules.lifecycle.application.OkDto;
import com.workzenhr.modules.lifecycle.application.TemplateCreateRequestDto;
import com.workzenhr.modules.lifecycle.application.TemplateListResponseDto;
import com.workzenhr.modules.lifecycle.application.TemplatePatchRequestDto;
import com.workzenhr.modules.lifecycle.application.TemplateResponseDto;
import com.workzenhr.modules.lifecycle.application.TemplateService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * /api/v1/tenant/lifecycle/templates — checklist template CRUD.
 * Port of {@code modules/lifecycle/api/lifecycle/templates/route.ts} and
 * {@code templates/[id]/route.ts} (perm {@code lifecycle:manage}).
 */
@RestController
@RequestMapping("/api/v1/tenant/lifecycle/templates")
public class TemplateController {

    private final TemplateService templateService;
    private final CurrentUserProvider currentUserProvider;

    public TemplateController(TemplateService templateService,
                              CurrentUserProvider currentUserProvider) {
        this.templateService = templateService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<TemplateListResponseDto> listTemplates() {
        return ApiResponse.ok(templateService.listTemplates(context()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TemplateResponseDto> createTemplate(
            @Valid @RequestBody TemplateCreateRequestDto body) {
        return ApiResponse.ok(templateService.createTemplate(context(), body));
    }

    @PatchMapping("/{id}")
    public ApiResponse<TemplateResponseDto> patchTemplate(
            @PathVariable String id,
            @Valid @RequestBody TemplatePatchRequestDto body) {
        return ApiResponse.ok(templateService.patchTemplate(context(), id, body));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<OkDto> deleteTemplate(@PathVariable String id) {
        return ApiResponse.ok(templateService.deleteTemplate(context(), id));
    }

    private LifecycleActorContext context() {
        CurrentUser actor = currentUserProvider.requireTenantUser("lifecycle:manage");
        return new LifecycleActorContext(actor.tenantId(), actor.email(), actor.role());
    }
}
