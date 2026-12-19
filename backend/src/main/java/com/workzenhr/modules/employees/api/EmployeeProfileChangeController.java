package com.workzenhr.modules.employees.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.ProfileChangeDecisionRequest;
import com.workzenhr.modules.employees.application.ProfileChangeRequestDTO;
import com.workzenhr.modules.employees.application.ProfileChangeRequestService;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * HR side of ESS profile change requests (issue #108), nested under the
 * employee. Reads require {@code employees:read}, the decision requires
 * {@code employees:write}; tenant + employee existence are enforced in
 * {@link ProfileChangeRequestService}. Approving applies the proposed edits,
 * writes effective-dated history and an employee event; rejecting writes
 * nothing to the record.
 */
@RestController
@RequestMapping("/api/v1/tenant/employees/{employeeId}/profile-change-requests")
public class EmployeeProfileChangeController {

    private static final String READ = "employees:read";
    private static final String WRITE = "employees:write";

    private final ProfileChangeRequestService profileChangeRequestService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeProfileChangeController(ProfileChangeRequestService profileChangeRequestService,
                                           EmployeeActorContextResolver actorContextResolver,
                                           CurrentUserProvider currentUserProvider) {
        this.profileChangeRequestService = profileChangeRequestService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public ApiResponse<List<ProfileChangeRequestDTO>> list(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(profileChangeRequestService.listForEmployee(ctx, employeeId));
    }

    @PatchMapping("/{id}")
    public ApiResponse<ProfileChangeRequestDTO> decide(
            @PathVariable String employeeId, @PathVariable String id,
            @Valid @RequestBody ProfileChangeDecisionRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EmployeeActorContext ctx = actorContextResolver.resolve();
        return ApiResponse.ok(profileChangeRequestService.decide(ctx, employeeId, id, body));
    }
}
