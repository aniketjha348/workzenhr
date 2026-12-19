package com.workzenhr.modules.employees.application;

import java.util.List;

/**
 * Employee profile child sections (V15): education, experience, skills,
 * certifications, dependants/nominees. Every operation is nested under an
 * employee: the employee must resolve inside the caller's tenant, and a
 * child row must belong to that employee (cross-employee or cross-tenant
 * ids read as not found). Reads are gated {@code employees:read} and
 * writes {@code employees:write} at the controller. Deletes are soft
 * ({@code deletedAt}), matching the organization entities. Patch semantics:
 * null means no change (Java record limitation, cf. EmployeePatchRequest).
 */
public interface EmployeeProfileService {

    List<EducationDTO> listEducation(EmployeeActorContext ctx, String employeeId);

    EducationDTO createEducation(EmployeeActorContext ctx, String employeeId, EducationCreateRequest request);

    EducationDTO patchEducation(EmployeeActorContext ctx, String employeeId, String id, EducationPatchRequest request);

    void deleteEducation(EmployeeActorContext ctx, String employeeId, String id);

    List<ExperienceDTO> listExperience(EmployeeActorContext ctx, String employeeId);

    ExperienceDTO createExperience(EmployeeActorContext ctx, String employeeId, ExperienceCreateRequest request);

    ExperienceDTO patchExperience(EmployeeActorContext ctx, String employeeId, String id, ExperiencePatchRequest request);

    void deleteExperience(EmployeeActorContext ctx, String employeeId, String id);

    List<SkillDTO> listSkills(EmployeeActorContext ctx, String employeeId);

    SkillDTO createSkill(EmployeeActorContext ctx, String employeeId, SkillCreateRequest request);

    SkillDTO patchSkill(EmployeeActorContext ctx, String employeeId, String id, SkillPatchRequest request);

    void deleteSkill(EmployeeActorContext ctx, String employeeId, String id);

    List<CertificationDTO> listCertifications(EmployeeActorContext ctx, String employeeId);

    CertificationDTO createCertification(EmployeeActorContext ctx, String employeeId, CertificationCreateRequest request);

    CertificationDTO patchCertification(EmployeeActorContext ctx, String employeeId, String id, CertificationPatchRequest request);

    void deleteCertification(EmployeeActorContext ctx, String employeeId, String id);

    List<DependantDTO> listDependants(EmployeeActorContext ctx, String employeeId);

    DependantDTO createDependant(EmployeeActorContext ctx, String employeeId, DependantCreateRequest request);

    DependantDTO patchDependant(EmployeeActorContext ctx, String employeeId, String id, DependantPatchRequest request);

    void deleteDependant(EmployeeActorContext ctx, String employeeId, String id);

    /**
     * Profile completeness for one employee (issue #108): percent of required
     * identity/contact/employment/section items filled, with the missing ones
     * so the detail page can link to where each is fixed.
     */
    ProfileCompletenessDTO completeness(EmployeeActorContext ctx, String employeeId);
}
