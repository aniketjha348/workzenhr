package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeCertification;
import com.workzenhr.modules.employees.domain.EmployeeDependant;
import com.workzenhr.modules.employees.domain.EmployeeEducation;
import com.workzenhr.modules.employees.domain.EmployeeExperience;
import com.workzenhr.modules.employees.domain.EmployeeSkill;
import com.workzenhr.modules.employees.infrastructure.EmployeeCertificationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeDependantRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEducationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeExperienceRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeSkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Employee profile child sections (V15): education, experience, skills,
 * certifications, dependants/nominees. Tenant always comes from the actor
 * context; the parent employee must resolve in-tenant before any section
 * read/write, and each child row is loaded by (id, tenant, employee) so a
 * row belonging to another employee reads as not found. Patch: null means
 * no change; non-null blank strings clear via blankToNull. Dates must be
 * real YYYY-MM-DD calendar dates when present. Delete is soft.
 */
@Service
@Transactional
public class EmployeeProfileServiceImpl implements EmployeeProfileService {

    private static final Set<String> PROFICIENCIES = Set.of("BEGINNER", "INTERMEDIATE", "ADVANCED", "EXPERT");

    private final EmployeeRepository employeeRepository;
    private final EmployeeEducationRepository educationRepository;
    private final EmployeeExperienceRepository experienceRepository;
    private final EmployeeSkillRepository skillRepository;
    private final EmployeeCertificationRepository certificationRepository;
    private final EmployeeDependantRepository dependantRepository;

    public EmployeeProfileServiceImpl(EmployeeRepository employeeRepository,
                                      EmployeeEducationRepository educationRepository,
                                      EmployeeExperienceRepository experienceRepository,
                                      EmployeeSkillRepository skillRepository,
                                      EmployeeCertificationRepository certificationRepository,
                                      EmployeeDependantRepository dependantRepository) {
        this.employeeRepository = employeeRepository;
        this.educationRepository = educationRepository;
        this.experienceRepository = experienceRepository;
        this.skillRepository = skillRepository;
        this.certificationRepository = certificationRepository;
        this.dependantRepository = dependantRepository;
    }

    // ---- education ----

    @Override
    @Transactional(readOnly = true)
    public List<EducationDTO> listEducation(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        List<EducationDTO> out = new ArrayList<>();
        for (EmployeeEducation e : nullSafe(educationRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId))) {
            out.add(toDTO(e));
        }
        return out;
    }

    @Override
    public EducationDTO createEducation(EmployeeActorContext ctx, String employeeId, EducationCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("Education details are required.");
        }
        requireDates(request.startDate(), request.endDate());
        EmployeeEducation row = new EmployeeEducation();
        row.setTenantId(tenantId);
        row.setEmployeeId(employeeId);
        row.setInstitution(requireText(request.institution(), "Institution is required."));
        row.setDegree(requireText(request.degree(), "Degree is required."));
        row.setFieldOfStudy(blankToNull(request.fieldOfStudy()));
        row.setStartDate(blankToNull(request.startDate()));
        row.setEndDate(blankToNull(request.endDate()));
        Instant now = Instant.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        EmployeeEducation saved = educationRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public EducationDTO patchEducation(EmployeeActorContext ctx, String employeeId, String id, EducationPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        EmployeeEducation row = requireEducation(tenantId, employeeId, id);
        requireDates(request.startDate(), request.endDate());
        if (request.institution() != null) row.setInstitution(requireText(request.institution(), "Institution is required."));
        if (request.degree() != null) row.setDegree(requireText(request.degree(), "Degree is required."));
        if (request.fieldOfStudy() != null) row.setFieldOfStudy(blankToNull(request.fieldOfStudy()));
        if (request.startDate() != null) row.setStartDate(blankToNull(request.startDate()));
        if (request.endDate() != null) row.setEndDate(blankToNull(request.endDate()));
        row.setUpdatedAt(Instant.now());
        EmployeeEducation saved = educationRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public void deleteEducation(EmployeeActorContext ctx, String employeeId, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        EmployeeEducation row = requireEducation(tenantId, employeeId, id);
        Instant now = Instant.now();
        row.setDeletedAt(now);
        row.setUpdatedAt(now);
        educationRepository.save(row);
    }

    // ---- experience ----

    @Override
    @Transactional(readOnly = true)
    public List<ExperienceDTO> listExperience(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        List<ExperienceDTO> out = new ArrayList<>();
        for (EmployeeExperience e : nullSafe(experienceRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId))) {
            out.add(toDTO(e));
        }
        return out;
    }

    @Override
    public ExperienceDTO createExperience(EmployeeActorContext ctx, String employeeId, ExperienceCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("Experience details are required.");
        }
        requireDates(request.startDate(), request.endDate());
        EmployeeExperience row = new EmployeeExperience();
        row.setTenantId(tenantId);
        row.setEmployeeId(employeeId);
        row.setEmployer(requireText(request.employer(), "Employer is required."));
        row.setJobTitle(requireText(request.jobTitle(), "Job title is required."));
        row.setStartDate(blankToNull(request.startDate()));
        row.setEndDate(blankToNull(request.endDate()));
        row.setDescription(blankToNull(request.description()));
        Instant now = Instant.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        EmployeeExperience saved = experienceRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public ExperienceDTO patchExperience(EmployeeActorContext ctx, String employeeId, String id, ExperiencePatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        EmployeeExperience row = requireExperience(tenantId, employeeId, id);
        requireDates(request.startDate(), request.endDate());
        if (request.employer() != null) row.setEmployer(requireText(request.employer(), "Employer is required."));
        if (request.jobTitle() != null) row.setJobTitle(requireText(request.jobTitle(), "Job title is required."));
        if (request.startDate() != null) row.setStartDate(blankToNull(request.startDate()));
        if (request.endDate() != null) row.setEndDate(blankToNull(request.endDate()));
        if (request.description() != null) row.setDescription(blankToNull(request.description()));
        row.setUpdatedAt(Instant.now());
        EmployeeExperience saved = experienceRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public void deleteExperience(EmployeeActorContext ctx, String employeeId, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        EmployeeExperience row = requireExperience(tenantId, employeeId, id);
        Instant now = Instant.now();
        row.setDeletedAt(now);
        row.setUpdatedAt(now);
        experienceRepository.save(row);
    }

    // ---- skills ----

    @Override
    @Transactional(readOnly = true)
    public List<SkillDTO> listSkills(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        List<SkillDTO> out = new ArrayList<>();
        for (EmployeeSkill s : nullSafe(skillRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId))) {
            out.add(toDTO(s));
        }
        return out;
    }

    @Override
    public SkillDTO createSkill(EmployeeActorContext ctx, String employeeId, SkillCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("Skill details are required.");
        }
        EmployeeSkill row = new EmployeeSkill();
        row.setTenantId(tenantId);
        row.setEmployeeId(employeeId);
        row.setSkillName(requireText(request.skillName(), "Skill name is required."));
        row.setProficiency(requireProficiency(request.proficiency()));
        Instant now = Instant.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        EmployeeSkill saved = skillRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public SkillDTO patchSkill(EmployeeActorContext ctx, String employeeId, String id, SkillPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        EmployeeSkill row = requireSkill(tenantId, employeeId, id);
        if (request.skillName() != null) row.setSkillName(requireText(request.skillName(), "Skill name is required."));
        if (request.proficiency() != null) row.setProficiency(requireProficiency(request.proficiency()));
        row.setUpdatedAt(Instant.now());
        EmployeeSkill saved = skillRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public void deleteSkill(EmployeeActorContext ctx, String employeeId, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        EmployeeSkill row = requireSkill(tenantId, employeeId, id);
        Instant now = Instant.now();
        row.setDeletedAt(now);
        row.setUpdatedAt(now);
        skillRepository.save(row);
    }

    // ---- certifications ----

    @Override
    @Transactional(readOnly = true)
    public List<CertificationDTO> listCertifications(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        List<CertificationDTO> out = new ArrayList<>();
        for (EmployeeCertification c : nullSafe(certificationRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId))) {
            out.add(toDTO(c));
        }
        return out;
    }

    @Override
    public CertificationDTO createCertification(EmployeeActorContext ctx, String employeeId, CertificationCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("Certification details are required.");
        }
        EmployeeMappingSupport.requireRealDateIfPresent(request.issuedDate(), "Issued date");
        EmployeeMappingSupport.requireRealDateIfPresent(request.expiryDate(), "Expiry date");
        EmployeeCertification row = new EmployeeCertification();
        row.setTenantId(tenantId);
        row.setEmployeeId(employeeId);
        row.setName(requireText(request.name(), "Certification name is required."));
        row.setIssuer(blankToNull(request.issuer()));
        row.setIssuedDate(blankToNull(request.issuedDate()));
        row.setExpiryDate(blankToNull(request.expiryDate()));
        Instant now = Instant.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        EmployeeCertification saved = certificationRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public CertificationDTO patchCertification(EmployeeActorContext ctx, String employeeId, String id, CertificationPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        EmployeeCertification row = requireCertification(tenantId, employeeId, id);
        EmployeeMappingSupport.requireRealDateIfPresent(request.issuedDate(), "Issued date");
        EmployeeMappingSupport.requireRealDateIfPresent(request.expiryDate(), "Expiry date");
        if (request.name() != null) row.setName(requireText(request.name(), "Certification name is required."));
        if (request.issuer() != null) row.setIssuer(blankToNull(request.issuer()));
        if (request.issuedDate() != null) row.setIssuedDate(blankToNull(request.issuedDate()));
        if (request.expiryDate() != null) row.setExpiryDate(blankToNull(request.expiryDate()));
        row.setUpdatedAt(Instant.now());
        EmployeeCertification saved = certificationRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public void deleteCertification(EmployeeActorContext ctx, String employeeId, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        EmployeeCertification row = requireCertification(tenantId, employeeId, id);
        Instant now = Instant.now();
        row.setDeletedAt(now);
        row.setUpdatedAt(now);
        certificationRepository.save(row);
    }

    // ---- dependants / nominees ----

    @Override
    @Transactional(readOnly = true)
    public List<DependantDTO> listDependants(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        List<DependantDTO> out = new ArrayList<>();
        for (EmployeeDependant d : nullSafe(dependantRepository
                .findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId))) {
            out.add(toDTO(d));
        }
        return out;
    }

    @Override
    public DependantDTO createDependant(EmployeeActorContext ctx, String employeeId, DependantCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("Dependant details are required.");
        }
        EmployeeMappingSupport.requireRealDateIfPresent(request.dateOfBirth(), "Date of birth");
        requireNomineePct(request.nomineePct());
        EmployeeDependant row = new EmployeeDependant();
        row.setTenantId(tenantId);
        row.setEmployeeId(employeeId);
        row.setName(requireText(request.name(), "Dependant name is required."));
        row.setRelation(blankToNull(request.relation()));
        row.setDateOfBirth(blankToNull(request.dateOfBirth()));
        row.setNominee(request.nominee() == null ? Boolean.FALSE : request.nominee());
        row.setNomineePct(request.nomineePct());
        Instant now = Instant.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        EmployeeDependant saved = dependantRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public DependantDTO patchDependant(EmployeeActorContext ctx, String employeeId, String id, DependantPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        EmployeeDependant row = requireDependant(tenantId, employeeId, id);
        EmployeeMappingSupport.requireRealDateIfPresent(request.dateOfBirth(), "Date of birth");
        requireNomineePct(request.nomineePct());
        if (request.name() != null) row.setName(requireText(request.name(), "Dependant name is required."));
        if (request.relation() != null) row.setRelation(blankToNull(request.relation()));
        if (request.dateOfBirth() != null) row.setDateOfBirth(blankToNull(request.dateOfBirth()));
        if (request.nominee() != null) row.setNominee(request.nominee());
        if (request.nomineePct() != null) row.setNomineePct(request.nomineePct());
        row.setUpdatedAt(Instant.now());
        EmployeeDependant saved = dependantRepository.save(row);
        return toDTO(saved != null ? saved : row);
    }

    @Override
    public void deleteDependant(EmployeeActorContext ctx, String employeeId, String id) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        requireEmployee(tenantId, employeeId);
        EmployeeDependant row = requireDependant(tenantId, employeeId, id);
        Instant now = Instant.now();
        row.setDeletedAt(now);
        row.setUpdatedAt(now);
        dependantRepository.save(row);
    }

    // ---- completeness ----

    @Override
    @Transactional(readOnly = true)
    public ProfileCompletenessDTO completeness(EmployeeActorContext ctx, String employeeId) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        Employee employee = requireEmployee(tenantId, employeeId);
        List<ProfileCompletenessItemDTO> missing = new ArrayList<>();
        int total = 0;

        // Personal identity & contact.
        total = check(missing, total, "email", "Email address", "personal", employee.getEmail());
        total = check(missing, total, "phone", "Phone number", "personal", employee.getPhone());
        total = check(missing, total, "dateOfBirth", "Date of birth", "personal", employee.getDateOfBirth());
        total = check(missing, total, "gender", "Gender", "personal", employee.getGender());
        total = check(missing, total, "emergencyContactName", "Emergency contact name", "personal",
                employee.getEmergencyContactName());
        total = check(missing, total, "emergencyContactPhone", "Emergency contact phone", "personal",
                employee.getEmergencyContactPhone());

        // Employment placement.
        total = check(missing, total, "departmentId", "Department", "employment", employee.getDepartmentId());
        total = check(missing, total, "designationId", "Designation", "employment", employee.getDesignationId());
        total = check(missing, total, "managerId", "Reporting manager", "employment", employee.getManagerId());
        total = check(missing, total, "joiningDate", "Joining date", "employment", employee.getJoiningDate());
        total = check(missing, total, "workLocation", "Work location", "employment", employee.getWorkLocation());

        // Profile sections: at least one row each. Dependants and
        // certifications are optional and never counted.
        total = checkSection(missing, total, "education", "Education", "education",
                educationRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId));
        total = checkSection(missing, total, "experience", "Experience", "experience",
                experienceRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId));
        total = checkSection(missing, total, "skills", "Skills", "skills",
                skillRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(tenantId, employeeId));

        int completed = total - missing.size();
        int percent = total == 0 ? 100 : (int) Math.round(completed * 100.0 / total);
        return new ProfileCompletenessDTO(percent, completed, total, missing);
    }

    private static int check(List<ProfileCompletenessItemDTO> missing, int total,
                             String key, String label, String section, String value) {
        if (value == null || value.isBlank()) {
            missing.add(new ProfileCompletenessItemDTO(key, label, section));
        }
        return total + 1;
    }

    private static int checkSection(List<ProfileCompletenessItemDTO> missing, int total,
                                    String key, String label, String section, List<?> rows) {
        if (rows == null || rows.isEmpty()) {
            missing.add(new ProfileCompletenessItemDTO(key, label, section));
        }
        return total + 1;
    }

    // ---- helpers ----

    private Employee requireEmployee(String tenantId, String employeeId) {
        if (employeeId == null || employeeId.isBlank()) {
            throw new BusinessException("Employee not found.");
        }
        return employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .orElseThrow(() -> new BusinessException("Employee not found."));
    }

    private EmployeeEducation requireEducation(String tenantId, String employeeId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return educationRepository.findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(id, tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    private EmployeeExperience requireExperience(String tenantId, String employeeId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return experienceRepository.findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(id, tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    private EmployeeSkill requireSkill(String tenantId, String employeeId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return skillRepository.findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(id, tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    private EmployeeCertification requireCertification(String tenantId, String employeeId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return certificationRepository.findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(id, tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    private EmployeeDependant requireDependant(String tenantId, String employeeId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return dependantRepository.findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(id, tenantId, employeeId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    private static void requireDates(String first, String second) {
        EmployeeMappingSupport.requireRealDateIfPresent(first, "Start date");
        EmployeeMappingSupport.requireRealDateIfPresent(second, "End date");
    }

    private static String requireProficiency(String proficiency) {
        String value = blankToNull(proficiency);
        if (value == null) {
            return null;
        }
        String upper = value.toUpperCase(java.util.Locale.ROOT);
        if (!PROFICIENCIES.contains(upper)) {
            throw new BusinessException("Invalid proficiency \"" + proficiency
                    + "\". Expected one of BEGINNER, INTERMEDIATE, ADVANCED, EXPERT.");
        }
        return upper;
    }

    private static void requireNomineePct(Integer pct) {
        if (pct != null && (pct < 0 || pct > 100)) {
            throw new BusinessException("Nominee percentage must be between 0 and 100.");
        }
    }

    private static String requireText(String value, String message) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            throw new BusinessException(message);
        }
        return trimmed;
    }

    private static String blankToNull(String value) {
        return EmployeeMappingSupport.blankToNull(value);
    }

    private static EducationDTO toDTO(EmployeeEducation e) {
        return new EducationDTO(e.getId(), e.getEmployeeId(), e.getInstitution(), e.getDegree(),
                e.getFieldOfStudy(), e.getStartDate(), e.getEndDate());
    }

    private static ExperienceDTO toDTO(EmployeeExperience e) {
        return new ExperienceDTO(e.getId(), e.getEmployeeId(), e.getEmployer(), e.getJobTitle(),
                e.getStartDate(), e.getEndDate(), e.getDescription());
    }

    private static SkillDTO toDTO(EmployeeSkill s) {
        return new SkillDTO(s.getId(), s.getEmployeeId(), s.getSkillName(), s.getProficiency());
    }

    private static CertificationDTO toDTO(EmployeeCertification c) {
        return new CertificationDTO(c.getId(), c.getEmployeeId(), c.getName(), c.getIssuer(),
                c.getIssuedDate(), c.getExpiryDate());
    }

    private static DependantDTO toDTO(EmployeeDependant d) {
        return new DependantDTO(d.getId(), d.getEmployeeId(), d.getName(), d.getRelation(),
                d.getDateOfBirth(), d.getNominee(), d.getNomineePct());
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
