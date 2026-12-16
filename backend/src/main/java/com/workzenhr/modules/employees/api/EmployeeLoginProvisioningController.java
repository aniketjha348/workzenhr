package com.workzenhr.modules.employees.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.EmployeeLoginProvisionRequest;
import com.workzenhr.modules.employees.application.EmployeeLoginProvisionResponse;
import com.workzenhr.modules.employees.application.EmployeeLoginProvisioningService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Login provisioning endpoint (Wave BK follow-up), kept in its own controller
 * so {@code EmployeeController} stays untouched. Mirrors that controller's
 * actor/permission pattern exactly: the session gate
 * ({@code employees:write}) and the tenant/actor context come from
 * {@link CurrentUserProvider} + {@link EmployeeActorContextResolver}; no
 * request header is ever read.
 *
 * <p>{@code POST /api/v1/tenant/employees/{id}/provision-login} — creates the
 * linked TenantUser login for an existing employee (201, masked response).
 */
@RestController
@RequestMapping("/api/v1/tenant/employees")
public class EmployeeLoginProvisioningController {

    private static final String WRITE = "employees:write";

    private final EmployeeLoginProvisioningService provisioningService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeLoginProvisioningController(EmployeeLoginProvisioningService provisioningService,
                                               EmployeeActorContextResolver actorContextResolver,
                                               CurrentUserProvider currentUserProvider) {
        this.provisioningService = provisioningService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    /** POST /api/v1/tenant/employees/{id}/provision-login — provision login (employees:write), 201. */
    @PostMapping("/{id}/provision-login")
    public ResponseEntity<ApiResponse<EmployeeLoginProvisionResponse>> provisionLogin(
            @PathVariable String id,
            @Valid @RequestBody EmployeeLoginProvisionRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        EmployeeLoginProvisionResponse created = provisioningService.provisionLogin(ctx, id, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }
}
