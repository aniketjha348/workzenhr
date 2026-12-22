package com.workzenhr.modules.employees.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.employees.application.IdCardDtos;
import com.workzenhr.modules.employees.application.IdCardService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Tenant employee ID card management endpoints ({@code /api/v1/tenant/id-cards/**}). */
@RestController
@RequestMapping("/api/v1/tenant/id-cards")
public class IdCardController {

    private final IdCardService idCardService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public IdCardController(IdCardService idCardService,
                            EmployeeActorContextResolver actorContextResolver,
                            CurrentUserProvider currentUserProvider) {
        this.idCardService = idCardService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/templates")
    public ApiResponse<List<IdCardDtos.TemplateDto>> listTemplates() {
        currentUserProvider.requireTenantUser("employees:read");
        return ApiResponse.ok(idCardService.listTemplates(actorContextResolver.resolve()));
    }

    @PostMapping("/templates")
    public ResponseEntity<ApiResponse<IdCardDtos.TemplateDto>> createTemplate(
            @Valid @RequestBody IdCardDtos.CreateTemplateRequest body) {
        currentUserProvider.requireTenantUser("employees:write");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(idCardService.createTemplate(actorContextResolver.resolve(), body)));
    }

    @DeleteMapping("/templates/{id}")
    public ApiResponse<Boolean> deleteTemplate(@PathVariable String id) {
        currentUserProvider.requireTenantUser("employees:write");
        idCardService.deleteTemplate(actorContextResolver.resolve(), id);
        return ApiResponse.ok(Boolean.TRUE);
    }

    @GetMapping("/issuances")
    public ApiResponse<List<IdCardDtos.IssuanceDto>> listIssuances() {
        currentUserProvider.requireTenantUser("employees:read");
        return ApiResponse.ok(idCardService.listIssuances(actorContextResolver.resolve()));
    }

    @GetMapping("/me")
    public ApiResponse<List<IdCardDtos.IssuanceDto>> myCards() {
        currentUserProvider.requireTenantUser();
        return ApiResponse.ok(idCardService.listMyCards(actorContextResolver.resolve()));
    }

    @PostMapping("/issuances")
    public ResponseEntity<ApiResponse<IdCardDtos.IssuanceDto>> issue(
            @Valid @RequestBody IdCardDtos.IssueCardRequest body) {
        currentUserProvider.requireTenantUser("employees:write");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(idCardService.issue(actorContextResolver.resolve(), body)));
    }

    @PostMapping("/issuances/{id}/revoke")
    public ApiResponse<IdCardDtos.IssuanceDto> revoke(@PathVariable String id) {
        currentUserProvider.requireTenantUser("employees:write");
        return ApiResponse.ok(idCardService.revoke(actorContextResolver.resolve(), id));
    }
}
