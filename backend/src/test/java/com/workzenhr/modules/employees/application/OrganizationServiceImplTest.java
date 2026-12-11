package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Grade;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.GradeRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.OfficeLocationRepository;
import com.workzenhr.modules.employees.infrastructure.TeamRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests (Mockito, no Spring/DB) for {@link OrganizationServiceImpl}. */
class OrganizationServiceImplTest {

    private DepartmentRepository departmentRepository;
    private EmployeeRepository employeeRepository;
    private OrganizationServiceImpl service;

    private static final EmployeeActorContext CTX = new EmployeeActorContext(
            "tenant-1", "hr@example.com", "HR_ADMIN", "user-1", null, List.of());

    @BeforeEach
    void setUp() {
        departmentRepository = mock(DepartmentRepository.class);
        employeeRepository = mock(EmployeeRepository.class);
        service = new OrganizationServiceImpl(departmentRepository,
                mock(DesignationRepository.class), mock(TeamRepository.class),
                mock(OfficeLocationRepository.class), employeeRepository);
        when(departmentRepository.save(any(Department.class))).thenAnswer(invocation -> {
            Department d = invocation.getArgument(0);
            if (d.getId() == null) {
                d.setId("dept-new");
            }
            return d;
        });
    }

    @Test
    void createDepartmentUsesTenantFromContextAndSaves() {
        DepartmentDTO dto = service.createDepartment(CTX,
                new DepartmentCreateRequest("Engineering", "Build", null, "Pune", null));

        ArgumentCaptor<Department> captor = ArgumentCaptor.forClass(Department.class);
        verify(departmentRepository).save(captor.capture());
        assertEquals("tenant-1", captor.getValue().getTenantId());
        assertEquals("Engineering", dto.name());
        assertEquals(0L, dto.employeeCount());
    }

    @Test
    void createDepartmentDuplicateNamePerTenantRejected() {
        when(departmentRepository.existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(eq("tenant-1"), eq("Engineering")))
                .thenReturn(true);

        assertThrows(BusinessException.class,
                () -> service.createDepartment(CTX, new DepartmentCreateRequest("Engineering", null, null, null, null)));
        verify(departmentRepository, never()).save(any(Department.class));
    }

    @Test
    void deleteDepartmentInUseRejected() {
        Department dept = new Department();
        dept.setId("dept-1");
        dept.setTenantId("tenant-1");
        dept.setName("Engineering");
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.of(dept));
        when(employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDepartmentId(
                eq("tenant-1"), eq("EXITED"), eq("dept-1"))).thenReturn(3L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteOrganizationEntity(CTX, "departments", "dept-1"));
        assertTrue(ex.getMessage().contains("still has employees"));
    }

    @Test
    void deleteTeamSoftDeletesAndReturnsOk() {
        TeamRepository teamRepository = mock(TeamRepository.class);
        com.workzenhr.modules.employees.domain.Team team = new com.workzenhr.modules.employees.domain.Team();
        team.setId("team-1");
        team.setTenantId("tenant-1");
        team.setName("Platform");
        when(teamRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("team-1"), eq("tenant-1")))
                .thenReturn(Optional.of(team));
        OrganizationServiceImpl orgService = new OrganizationServiceImpl(departmentRepository,
                mock(DesignationRepository.class), teamRepository,
                mock(OfficeLocationRepository.class), employeeRepository);

        OrganizationDeleteResponse response = orgService.deleteOrganizationEntity(CTX, "teams", "team-1");

        assertTrue(response.ok());
        assertTrue(team.getDeletedAt() != null);
    }

    @Test
    void unknownKindRejected() {
        assertThrows(BusinessException.class,
                () -> service.deleteOrganizationEntity(CTX, "branches", "x"));
    }

    // ---------------------------------------------------------------- V15 hierarchy / grades

    private static Department dept(String id, String name, String parentId) {
        Department d = new Department();
        d.setId(id);
        d.setTenantId("tenant-1");
        d.setName(name);
        d.setParentId(parentId);
        return d;
    }

    private OrganizationServiceImpl serviceWith(GradeRepository gradeRepository, DesignationRepository designationRepository) {
        return new OrganizationServiceImpl(departmentRepository, designationRepository,
                mock(TeamRepository.class), mock(OfficeLocationRepository.class), employeeRepository, gradeRepository);
    }

    private void stubDepartmentsById(Department... departments) {
        Map<String, Department> byId = new HashMap<>();
        for (Department d : departments) {
            byId.put(d.getId(), d);
        }
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(any(String.class), eq("tenant-1")))
                .thenAnswer(invocation -> Optional.ofNullable(byId.get(invocation.getArgument(0))));
        when(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(eq("tenant-1")))
                .thenReturn(List.of(departments));
    }

    @Test
    void createDepartmentWithParentStoresParentId() {
        Department parent = dept("dept-root", "Company", null);
        stubDepartmentsById(parent);

        DepartmentDTO dto = service.createDepartment(CTX,
                new DepartmentCreateRequest("Platform", null, null, null, "dept-root"));

        ArgumentCaptor<Department> captor = ArgumentCaptor.forClass(Department.class);
        verify(departmentRepository).save(captor.capture());
        assertEquals("dept-root", captor.getValue().getParentId());
        assertEquals("dept-root", dto.parentId());
        assertEquals("Company", dto.parentName());
    }

    @Test
    void createDepartmentUnknownParentRejected() {
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(any(String.class), eq("tenant-1")))
                .thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.createDepartment(CTX,
                        new DepartmentCreateRequest("Platform", null, null, null, "dept-ghost")));
        assertEquals("Department not found.", ex.getMessage());
        verify(departmentRepository, never()).save(any(Department.class));
    }

    @Test
    void patchDepartmentSelfParentRejected() {
        Department root = dept("dept-1", "Engineering", null);
        stubDepartmentsById(root);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchDepartment(CTX, "dept-1",
                        new DepartmentPatchRequest(null, null, null, null, "dept-1")));
        assertTrue(ex.getMessage().contains("own parent"), ex.getMessage());
    }

    @Test
    void patchDepartmentDescendantParentRejectedAsCircular() {
        Department a = dept("dept-a", "A", null);
        Department b = dept("dept-b", "B", "dept-a");
        Department c = dept("dept-c", "C", "dept-b");
        stubDepartmentsById(a, b, c);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.patchDepartment(CTX, "dept-a",
                        new DepartmentPatchRequest(null, null, null, null, "dept-c")));
        assertTrue(ex.getMessage().contains("circular"), ex.getMessage());
        assertEquals(null, a.getParentId(), "rejected patch must not mutate the department");
    }

    @Test
    void patchDepartmentEmptyParentMovesToRoot() {
        Department child = dept("dept-child", "Platform", "dept-root");
        stubDepartmentsById(child, dept("dept-root", "Company", null));

        DepartmentDTO dto = service.patchDepartment(CTX, "dept-child",
                new DepartmentPatchRequest(null, null, null, null, ""));

        assertEquals(null, dto.parentId());
        assertEquals(null, child.getParentId());
    }

    @Test
    void departmentTreeNestsChildrenAndTreatsOrphansAsRoots() {
        Department root = dept("dept-root", "Engineering", null);
        Department platform = dept("dept-platform", "Platform", "dept-root");
        Department infra = dept("dept-infra", "Infra", "dept-platform");
        Department orphan = dept("dept-orphan", "Ghost", "dept-missing");
        stubDepartmentsById(root, orphan, infra, platform);

        List<DepartmentTreeNodeDTO> tree = service.getDepartmentTree(CTX);

        assertEquals(2, tree.size());
        assertEquals("Engineering", tree.get(0).name());
        assertEquals("Ghost", tree.get(1).name());
        assertEquals(1, tree.get(0).children().size());
        DepartmentTreeNodeDTO platformNode = tree.get(0).children().get(0);
        assertEquals("Platform", platformNode.name());
        assertEquals("dept-root", platformNode.parentId());
        assertEquals(1, platformNode.children().size());
        assertEquals("Infra", platformNode.children().get(0).name());
        assertTrue(tree.get(1).children().isEmpty());
    }

    @Test
    void deleteDepartmentWithChildrenRejected() {
        Department root = dept("dept-1", "Engineering", null);
        when(departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("dept-1"), eq("tenant-1")))
                .thenReturn(Optional.of(root));
        when(departmentRepository.existsByTenantIdAndParentIdAndDeletedAtIsNull(eq("tenant-1"), eq("dept-1")))
                .thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteOrganizationEntity(CTX, "departments", "dept-1"));
        assertTrue(ex.getMessage().contains("child departments"), ex.getMessage());
    }

    @Test
    void createGradeHappyPathAndDuplicateRejected() {
        GradeRepository gradeRepository = mock(GradeRepository.class);
        when(gradeRepository.save(any(Grade.class))).thenAnswer(invocation -> {
            Grade g = invocation.getArgument(0);
            g.setId("grade-1");
            return g;
        });
        OrganizationServiceImpl orgService = serviceWith(gradeRepository, mock(DesignationRepository.class));

        GradeDTO dto = orgService.createGrade(CTX, new GradeCreateRequest("G5", 5, "Senior band"));
        assertEquals("grade-1", dto.id());
        assertEquals("G5", dto.name());
        assertEquals(5, dto.level());

        when(gradeRepository.existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(eq("tenant-1"), eq("G5")))
                .thenReturn(true);
        assertThrows(BusinessException.class,
                () -> orgService.createGrade(CTX, new GradeCreateRequest("G5", 5, null)));
    }

    @Test
    void deleteGradeStillLinkedToDesignationRejected() {
        GradeRepository gradeRepository = mock(GradeRepository.class);
        Grade grade = new Grade();
        grade.setId("grade-1");
        grade.setTenantId("tenant-1");
        grade.setName("G5");
        when(gradeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("grade-1"), eq("tenant-1")))
                .thenReturn(Optional.of(grade));
        DesignationRepository designationRepository = mock(DesignationRepository.class);
        when(designationRepository.countByTenantIdAndGradeIdAndDeletedAtIsNull(eq("tenant-1"), eq("grade-1")))
                .thenReturn(2L);
        OrganizationServiceImpl orgService = serviceWith(gradeRepository, designationRepository);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> orgService.deleteOrganizationEntity(CTX, "grades", "grade-1"));
        assertTrue(ex.getMessage().contains("designations"), ex.getMessage());
        assertEquals(null, grade.getDeletedAt());
    }

    @Test
    void createDesignationUnknownGradeRejected() {
        GradeRepository gradeRepository = mock(GradeRepository.class);
        when(gradeRepository.findByIdAndTenantIdAndDeletedAtIsNull(eq("grade-ghost"), eq("tenant-1")))
                .thenReturn(Optional.empty());
        OrganizationServiceImpl orgService = serviceWith(gradeRepository, mock(DesignationRepository.class));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> orgService.createDesignation(CTX,
                        new DesignationCreateRequest("SDE", null, null, "grade-ghost")));
        assertEquals("Grade not found.", ex.getMessage());
    }
}
