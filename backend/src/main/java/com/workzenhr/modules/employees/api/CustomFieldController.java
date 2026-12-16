package com.workzenhr.modules.employees.api;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.auth.application.CurrentUserProvider;
import com.workzenhr.modules.employees.application.CustomFieldDefCreateRequest;
import com.workzenhr.modules.employees.application.CustomFieldDefDTO;
import com.workzenhr.modules.employees.application.CustomFieldDefPatchRequest;
import com.workzenhr.modules.employees.application.CustomFieldReEncryptAsyncRequest;
import com.workzenhr.modules.employees.application.CustomFieldReEncryptRequest;
import com.workzenhr.modules.employees.application.CustomFieldReEncryptResultDTO;
import com.workzenhr.modules.employees.application.CustomFieldRotationJobDTO;
import com.workzenhr.modules.employees.application.CustomFieldService;
import com.workzenhr.modules.employees.application.CustomFieldValueDTO;
import com.workzenhr.modules.employees.application.CustomFieldValuesRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Employee-scoped custom fields (V24, v1):
 * <ul>
 *   <li>Definitions under {@code /custom-fields/defs} (tenant-owned, flat,
 *       {@code EMPLOYEE} only).</li>
 *   <li>Values under {@code /{employeeId}/custom-fields} (definition joined
 *       with the employee's value; sensitive values masked unless the caller
 *       holds {@code employees:read_salary} — enforced in the service).</li>
 * </ul>
 * Reads require {@code employees:read}, writes {@code employees:write};
 * tenant + employee existence are enforced in {@link CustomFieldService},
 * mirroring {@link EmployeeProfileController}'s session handling exactly.
 * Definition delete is soft and returns {@code true} like the organization
 * delete envelope; clearing a value is {@code PUT} with a {@code null}
 * (or blank) entry for its field key.
 */
@RestController
@RequestMapping("/api/v1/tenant/employees")
public class CustomFieldController {
    private static final String READ = "employees:read";

    private static final String WRITE = "employees:write";


    private final CustomFieldService customFieldService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public CustomFieldController(CustomFieldService customFieldService,
                                 EmployeeActorContextResolver actorContextResolver,
                                 CurrentUserProvider currentUserProvider) {
        this.customFieldService = customFieldService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    // ---- definitions ----

    @GetMapping("/custom-fields/defs")
    public ApiResponse<List<CustomFieldDefDTO>> listDefs() {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(customFieldService.listDefs(actorContextResolver.resolve()));
    }

    @PostMapping("/custom-fields/defs")
    public ResponseEntity<ApiResponse<CustomFieldDefDTO>> createDef(
            @Valid @RequestBody CustomFieldDefCreateRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        CustomFieldDefDTO created = customFieldService.createDef(actorContextResolver.resolve(), body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @PatchMapping("/custom-fields/defs/{defId}")
    public ApiResponse<CustomFieldDefDTO> patchDef(
            @PathVariable String defId, @Valid @RequestBody CustomFieldDefPatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(customFieldService.patchDef(actorContextResolver.resolve(), defId, body));
    }

    @DeleteMapping("/custom-fields/defs/{defId}")
    public ApiResponse<Boolean> deleteDef(@PathVariable String defId) {
        currentUserProvider.requireTenantUser(WRITE);
        customFieldService.deleteDef(actorContextResolver.resolve(), defId);
        return ApiResponse.ok(Boolean.TRUE);
    }

    /**
     * Tenant-wide encryption-key rotation (round 3): re-encrypts every
     * {@code enc:v1:} sensitive text value from {@code oldKeyBase64} to
     * {@code newKeyBase64}; counts-only response. The new key is effective
     * for this operation only — operations must afterwards set
     * {@code WORKZENHR_CUSTOM_FIELDS_ENCRYPTION_KEY} to the new key and
     * restart/redeploy (see {@link CustomFieldService#reEncryptValues}).
     */
    @PostMapping("/custom-fields/defs/re-encrypt")
    public ApiResponse<CustomFieldReEncryptResultDTO> reEncryptValues(
            @Valid @RequestBody CustomFieldReEncryptRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(customFieldService.reEncryptValues(actorContextResolver.resolve(), body));
    }

    /**
     * Async rotation enqueue (round 3, V36): creates a durable job the
     * {@code custom-fields-rotate} worker drains; counts-only status DTO.
     */
    @PostMapping("/custom-fields/defs/re-encrypt-async")
    public ApiResponse<CustomFieldRotationJobDTO> startReEncryptAsync(
            @RequestBody(required = false) CustomFieldReEncryptAsyncRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(customFieldService.startReEncryptAsync(actorContextResolver.resolve(), body));
    }

    @GetMapping("/custom-fields/defs/re-encrypt/{jobId}")
    public ApiResponse<CustomFieldRotationJobDTO> getRotationJob(@PathVariable String jobId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(customFieldService.getRotationJob(actorContextResolver.resolve(), jobId));
    }

    // ---- values ----

    @GetMapping("/{employeeId}/custom-fields")
    public ApiResponse<List<CustomFieldValueDTO>> listValues(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(customFieldService.listValues(actorContextResolver.resolve(), employeeId));
    }

    @PutMapping("/{employeeId}/custom-fields")
    public ApiResponse<List<CustomFieldValueDTO>> putValues(
            @PathVariable String employeeId, @Valid @RequestBody CustomFieldValuesRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(customFieldService.putValues(actorContextResolver.resolve(), employeeId, body));
    }
}
