package com.workzenhr.modules.employees.api;

import com.workzenhr.modules.auth.application.CurrentUserProvider;

import com.workzenhr.common.ApiResponse;
import com.workzenhr.modules.employees.application.CertificationCreateRequest;
import com.workzenhr.modules.employees.application.CertificationDTO;
import com.workzenhr.modules.employees.application.CertificationPatchRequest;
import com.workzenhr.modules.employees.application.DependantCreateRequest;
import com.workzenhr.modules.employees.application.DependantDTO;
import com.workzenhr.modules.employees.application.DependantPatchRequest;
import com.workzenhr.modules.employees.application.EducationCreateRequest;
import com.workzenhr.modules.employees.application.EducationDTO;
import com.workzenhr.modules.employees.application.EducationPatchRequest;
import com.workzenhr.modules.employees.application.EmployeeActorContext;
import com.workzenhr.modules.employees.application.EmployeeProfileService;
import com.workzenhr.modules.employees.application.ExperienceCreateRequest;
import com.workzenhr.modules.employees.application.ExperienceDTO;
import com.workzenhr.modules.employees.application.ExperiencePatchRequest;
import com.workzenhr.modules.employees.application.ProfileCompletenessDTO;
import com.workzenhr.modules.employees.application.SkillCreateRequest;
import com.workzenhr.modules.employees.application.SkillDTO;
import com.workzenhr.modules.employees.application.SkillPatchRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Employee profile child sections (V15), nested under the employee:
 * {@code /api/v1/tenant/employees/{employeeId}/education|experience|skills|
 * certifications|dependants}. Reads require {@code employees:read}, writes
 * {@code employees:write}; tenant + employee existence + row ownership are
 * enforced in {@link EmployeeProfileService}. Deletes are soft and return
 * {@code true} like the organization delete envelope.
 */
@RestController
@RequestMapping("/api/v1/tenant/employees/{employeeId}")
public class EmployeeProfileController {
    private static final String READ = "employees:read";

    private static final String WRITE = "employees:write";


    private final EmployeeProfileService profileService;
    private final EmployeeActorContextResolver actorContextResolver;
    private final CurrentUserProvider currentUserProvider;

    public EmployeeProfileController(EmployeeProfileService profileService,
                                     EmployeeActorContextResolver actorContextResolver,
                                     CurrentUserProvider currentUserProvider) {
        this.profileService = profileService;
        this.actorContextResolver = actorContextResolver;
        this.currentUserProvider = currentUserProvider;
    }

    /** Profile completeness meter (issue #108) for the detail page. */
    @GetMapping("/completeness")
    public ApiResponse<ProfileCompletenessDTO> completeness(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(profileService.completeness(actorContextResolver.resolve(), employeeId));
    }

    // ---- education ----

    @GetMapping("/education")
    public ApiResponse<List<EducationDTO>> listEducation(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(profileService.listEducation(actorContextResolver.resolve(), employeeId));
    }

    @PostMapping("/education")
    public ResponseEntity<ApiResponse<EducationDTO>> createEducation(
            @PathVariable String employeeId, @Valid @RequestBody EducationCreateRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        EducationDTO created = profileService.createEducation(actorContextResolver.resolve(), employeeId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @PatchMapping("/education/{id}")
    public ApiResponse<EducationDTO> patchEducation(
            @PathVariable String employeeId, @PathVariable String id,
            @Valid @RequestBody EducationPatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(profileService.patchEducation(actorContextResolver.resolve(), employeeId, id, body));
    }

    @DeleteMapping("/education/{id}")
    public ApiResponse<Boolean> deleteEducation(@PathVariable String employeeId, @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        profileService.deleteEducation(actorContextResolver.resolve(), employeeId, id);
        return ApiResponse.ok(Boolean.TRUE);
    }

    // ---- experience ----

    @GetMapping("/experience")
    public ApiResponse<List<ExperienceDTO>> listExperience(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(profileService.listExperience(actorContextResolver.resolve(), employeeId));
    }

    @PostMapping("/experience")
    public ResponseEntity<ApiResponse<ExperienceDTO>> createExperience(
            @PathVariable String employeeId, @Valid @RequestBody ExperienceCreateRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        ExperienceDTO created = profileService.createExperience(actorContextResolver.resolve(), employeeId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @PatchMapping("/experience/{id}")
    public ApiResponse<ExperienceDTO> patchExperience(
            @PathVariable String employeeId, @PathVariable String id,
            @Valid @RequestBody ExperiencePatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(profileService.patchExperience(actorContextResolver.resolve(), employeeId, id, body));
    }

    @DeleteMapping("/experience/{id}")
    public ApiResponse<Boolean> deleteExperience(@PathVariable String employeeId, @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        profileService.deleteExperience(actorContextResolver.resolve(), employeeId, id);
        return ApiResponse.ok(Boolean.TRUE);
    }

    // ---- skills ----

    @GetMapping("/skills")
    public ApiResponse<List<SkillDTO>> listSkills(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(profileService.listSkills(actorContextResolver.resolve(), employeeId));
    }

    @PostMapping("/skills")
    public ResponseEntity<ApiResponse<SkillDTO>> createSkill(
            @PathVariable String employeeId, @Valid @RequestBody SkillCreateRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        SkillDTO created = profileService.createSkill(actorContextResolver.resolve(), employeeId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @PatchMapping("/skills/{id}")
    public ApiResponse<SkillDTO> patchSkill(
            @PathVariable String employeeId, @PathVariable String id,
            @Valid @RequestBody SkillPatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(profileService.patchSkill(actorContextResolver.resolve(), employeeId, id, body));
    }

    @DeleteMapping("/skills/{id}")
    public ApiResponse<Boolean> deleteSkill(@PathVariable String employeeId, @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        profileService.deleteSkill(actorContextResolver.resolve(), employeeId, id);
        return ApiResponse.ok(Boolean.TRUE);
    }

    // ---- certifications ----

    @GetMapping("/certifications")
    public ApiResponse<List<CertificationDTO>> listCertifications(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(profileService.listCertifications(actorContextResolver.resolve(), employeeId));
    }

    @PostMapping("/certifications")
    public ResponseEntity<ApiResponse<CertificationDTO>> createCertification(
            @PathVariable String employeeId, @Valid @RequestBody CertificationCreateRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        CertificationDTO created = profileService.createCertification(actorContextResolver.resolve(), employeeId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @PatchMapping("/certifications/{id}")
    public ApiResponse<CertificationDTO> patchCertification(
            @PathVariable String employeeId, @PathVariable String id,
            @Valid @RequestBody CertificationPatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(profileService.patchCertification(actorContextResolver.resolve(), employeeId, id, body));
    }

    @DeleteMapping("/certifications/{id}")
    public ApiResponse<Boolean> deleteCertification(@PathVariable String employeeId, @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        profileService.deleteCertification(actorContextResolver.resolve(), employeeId, id);
        return ApiResponse.ok(Boolean.TRUE);
    }

    // ---- dependants / nominees ----

    @GetMapping("/dependants")
    public ApiResponse<List<DependantDTO>> listDependants(@PathVariable String employeeId) {
        currentUserProvider.requireTenantUser(READ);
        return ApiResponse.ok(profileService.listDependants(actorContextResolver.resolve(), employeeId));
    }

    @PostMapping("/dependants")
    public ResponseEntity<ApiResponse<DependantDTO>> createDependant(
            @PathVariable String employeeId, @Valid @RequestBody DependantCreateRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        DependantDTO created = profileService.createDependant(actorContextResolver.resolve(), employeeId, body);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created));
    }

    @PatchMapping("/dependants/{id}")
    public ApiResponse<DependantDTO> patchDependant(
            @PathVariable String employeeId, @PathVariable String id,
            @Valid @RequestBody DependantPatchRequest body) {
        currentUserProvider.requireTenantUser(WRITE);
        return ApiResponse.ok(profileService.patchDependant(actorContextResolver.resolve(), employeeId, id, body));
    }

    @DeleteMapping("/dependants/{id}")
    public ApiResponse<Boolean> deleteDependant(@PathVariable String employeeId, @PathVariable String id) {
        currentUserProvider.requireTenantUser(WRITE);
        profileService.deleteDependant(actorContextResolver.resolve(), employeeId, id);
        return ApiResponse.ok(Boolean.TRUE);
    }
}
