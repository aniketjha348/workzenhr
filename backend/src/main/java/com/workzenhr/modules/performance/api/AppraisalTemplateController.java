package com.workzenhr.modules.performance.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUser;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.performance.application.AppraisalTemplateDTO;
import com.workzenhr.modules.performance.application.AppraisalTemplateRequestDTO;
import com.workzenhr.modules.performance.application.AppraisalTemplateService;
import com.workzenhr.modules.performance.application.ReviewActorContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Appraisal template builder API (issue #113). Reads need a performance
 * permission; create/patch require {@code performance:manage_cycles} (checked
 * in the service, like the review/goal controllers).
 */
@RestController
@RequestMapping("/api/v1/tenant/performance/templates")
@Validated
public class AppraisalTemplateController {

    private final AppraisalTemplateService templateService;
    private final CurrentUserProvider currentUserProvider;

    public AppraisalTemplateController(AppraisalTemplateService templateService,
                                       CurrentUserProvider currentUserProvider) {
        this.templateService = templateService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<AppraisalTemplateDTO>> listTemplates() {
        return ApiResponse.ok(templateService.listTemplates(actorContext()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AppraisalTemplateDTO> createTemplate(
            @Valid @RequestBody AppraisalTemplateRequestDTO body) {
        return ApiResponse.ok(templateService.createTemplate(actorContext(), body));
    }

    @PatchMapping("/{id}")
    public ApiResponse<AppraisalTemplateDTO> patchTemplate(
            @PathVariable String id,
            @Valid @RequestBody AppraisalTemplateRequestDTO body) {
        return ApiResponse.ok(templateService.patchTemplate(actorContext(), id, body));
    }

    private ReviewActorContext actorContext() {
        CurrentUser user = currentUserProvider.requireTenantUser();
        return new ReviewActorContext(
                user.tenantId(),
                user.email(),
                user.role(),
                user.userId(),
                user.employeeId(),
                user.permissions() == null ? List.of() : List.copyOf(user.permissions()));
    }
}
