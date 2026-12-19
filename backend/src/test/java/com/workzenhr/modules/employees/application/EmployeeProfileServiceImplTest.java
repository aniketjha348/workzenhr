package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.modules.employees.domain.EmployeeDependant;
import com.workzenhr.modules.employees.domain.EmployeeEducation;
import com.workzenhr.modules.employees.domain.EmployeeExperience;
import com.workzenhr.modules.employees.infrastructure.EmployeeCertificationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeDependantRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeEducationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeExperienceRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeSkillRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link EmployeeProfileServiceImpl} (V15). */
class EmployeeProfileServiceImplTest {

    private EmployeeRepository employeeRepository;
    private EmployeeEducationRepository educationRepository;
    private EmployeeExperienceRepository experienceRepository;
    private EmployeeSkillRepository skillRepository;
    private EmployeeCertificationRepository certificationRepository;
    private EmployeeDependantRepository dependantRepository;
    private EmployeeProfileServiceImpl service;

    private static final EmployeeActorContext CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());

    @BeforeEach
    void setUp() {
        employeeRepository = mock(EmployeeRepository.class);
        educationRepository = mock(EmployeeEducationRepository.class);
        experienceRepository = mock(EmployeeExperienceRepository.class);
        skillRepository = mock(EmployeeSkillRepository.class);
        certificationRepository = mock(EmployeeCertificationRepository.class);
        dependantRepository = mock(EmployeeDependantRepository.class);
        service = new EmployeeProfileServiceImpl(employeeRepository, educationRepository, experienceRepository,
                skillRepository, certificationRepository, dependantRepository);

        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(educationRepository.save(any(EmployeeEducation.class))).thenAnswer(invocation -> {
            EmployeeEducation e = invocation.getArgument(0);
            if (e.getId() == null) e.setId("edu-1");
            return e;
        });
        when(dependantRepository.save(any(EmployeeDependant.class))).thenAnswer(invocation -> {
            EmployeeDependant d = invocation.getArgument(0);
            if (d.getId() == null) d.setId("dep-1");
            return d;
        });
        when(skillRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createEducationUsesTenantFromContextAndSaves() {
        EducationDTO dto = service.createEducation(CTX, "emp-1",
                new EducationCreateRequest("IIT Bombay", "B.Tech", "CS", "2016-08-01", "2020-05-31"));

        ArgumentCaptor<EmployeeEducation> captor = ArgumentCaptor.forClass(EmployeeEducation.class);
        verify(educationRepository).save(captor.capture());
        assertEquals("tenant-1", captor.getValue().getTenantId());
        assertEquals("emp-1", captor.getValue().getEmployeeId());
        assertEquals("IIT Bombay", dto.institution());
        assertEquals("B.Tech", dto.degree());
        assertEquals("2020-05-31", dto.endDate());
    }

    @Test
    void createEducationOnUnknownEmployeeRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createEducation(CTX, "emp-ghost",
                        new EducationCreateRequest("X", "Y", null, null, null)));
        assertEquals("Employee not found.", ex.getMessage());
        verify(educationRepository, never()).save(any());
    }

    @Test
    void patchRowBelongingToAnotherEmployeeReadsAsNotFound() {
        // findByIdAndTenantIdAndEmployeeId returns empty for another employee's row.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchEducation(CTX, "emp-1", "edu-other",
                        new EducationPatchRequest("Other Institute", null, null, null, null)));
        assertEquals("Record not found.", ex.getMessage());
    }

    @Test
    void createSkillRejectsInvalidProficiency() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createSkill(CTX, "emp-1", new SkillCreateRequest("Java", "WIZARD")));
        assertTrue(ex.getMessage().contains("proficiency"), ex.getMessage());
        verify(skillRepository, never()).save(any());
    }

    @Test
    void createDependantNomineePercentageValidated() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createDependant(CTX, "emp-1",
                        new DependantCreateRequest("Mom", "PARENT", "1960-01-01", Boolean.TRUE, 150)));
        assertTrue(ex.getMessage().contains("0 and 100"), ex.getMessage());
        verify(dependantRepository, never()).save(any());
    }

    @Test
    void createDependantHappyPathStoresNomineeShare() {
        DependantDTO dto = service.createDependant(CTX, "emp-1",
                new DependantCreateRequest("Mom", "PARENT", "1960-01-01", Boolean.TRUE, 60));

        assertEquals("dep-1", dto.id());
        assertEquals("Mom", dto.name());
        assertEquals(Boolean.TRUE, dto.nominee());
        assertEquals(60, dto.nomineePct());
    }

    @Test
    void deleteExperienceSoftDeletesRow() {
        EmployeeExperience row = new EmployeeExperience();
        row.setId("exp-1");
        row.setTenantId("tenant-1");
        row.setEmployeeId("emp-1");
        row.setEmployer("Acme");
        row.setJobTitle("Engineer");
        when(experienceRepository.findByIdAndTenantIdAndEmployeeIdAndDeletedAtIsNull(
                eq("exp-1"), eq("tenant-1"), eq("emp-1"))).thenReturn(Optional.of(row));

        service.deleteExperience(CTX, "emp-1", "exp-1");

        assertNotNull(row.getDeletedAt());
        verify(experienceRepository).save(row);
    }

    @Test
    void listCertificationsRejectsUnknownEmployee() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.listCertifications(CTX, "emp-ghost"));
        assertEquals("Employee not found.", ex.getMessage());
    }

    // ------------------------------------------------------------ completeness

    @Test
    void completenessCountsFilledItemsAndListsMissingOnes() {
        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        employee.setEmail("asha@example.com");
        employee.setPhone("9876543210");
        employee.setJoiningDate("2024-01-15");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        EmployeeEducation education = new EmployeeEducation();
        education.setId("edu-1");
        when(educationRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                eq("tenant-1"), eq("emp-1"))).thenReturn(List.of(education));

        ProfileCompletenessDTO result = service.completeness(CTX, "emp-1");

        // 14 required items, 4 filled (email, phone, joining date, education).
        assertEquals(14, result.total());
        assertEquals(4, result.completed());
        assertEquals(29, result.percent());
        List<String> missingKeys = result.missing().stream().map(ProfileCompletenessItemDTO::key).toList();
        assertTrue(missingKeys.contains("dateOfBirth"), missingKeys.toString());
        assertTrue(missingKeys.contains("departmentId"), missingKeys.toString());
        assertTrue(missingKeys.contains("experience"), missingKeys.toString());
        assertTrue(missingKeys.contains("skills"), missingKeys.toString());
        assertTrue(!missingKeys.contains("email"), missingKeys.toString());
        assertTrue(!missingKeys.contains("education"), missingKeys.toString());
        assertEquals(10, result.missing().size());
    }

    @Test
    void completenessIsHundredPercentWhenEverythingIsFilled() {
        Employee employee = new Employee();
        employee.setId("emp-1");
        employee.setTenantId("tenant-1");
        employee.setEmail("asha@example.com");
        employee.setPhone("9876543210");
        employee.setDateOfBirth("1995-04-12");
        employee.setGender("FEMALE");
        employee.setEmergencyContactName("Ravi");
        employee.setEmergencyContactPhone("9123456780");
        employee.setDepartmentId("dept-1");
        employee.setDesignationId("desig-1");
        employee.setManagerId("mgr-1");
        employee.setJoiningDate("2024-01-15");
        employee.setWorkLocation("Pune HQ");
        when(employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("emp-1"), eq("tenant-1")))
                .thenReturn(Optional.of(employee));
        when(educationRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                eq("tenant-1"), eq("emp-1"))).thenReturn(List.of(new EmployeeEducation()));
        when(experienceRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                eq("tenant-1"), eq("emp-1"))).thenReturn(List.of(new EmployeeExperience()));
        when(skillRepository.findByTenantIdAndEmployeeIdAndDeletedAtIsNullOrderByCreatedAtAsc(
                eq("tenant-1"), eq("emp-1"))).thenReturn(List.of(new com.workzenhr.modules.employees.domain.EmployeeSkill()));

        ProfileCompletenessDTO result = service.completeness(CTX, "emp-1");

        assertEquals(100, result.percent());
        assertEquals(14, result.completed());
        assertTrue(result.missing().isEmpty(), result.missing().toString());
    }

    @Test
    void completenessRejectsUnknownEmployee() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.completeness(CTX, "emp-ghost"));
        assertEquals("Employee not found.", ex.getMessage());
    }
}
