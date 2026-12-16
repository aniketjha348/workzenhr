package com.workzenhr.modules.employees.application;

import com.workzenhr.common.BusinessException;
import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.Grade;
import com.workzenhr.modules.employees.domain.OfficeLocation;
import com.workzenhr.modules.employees.domain.Team;
import com.workzenhr.modules.employees.infrastructure.DepartmentRepository;
import com.workzenhr.modules.employees.infrastructure.DesignationRepository;
import com.workzenhr.modules.employees.infrastructure.EmployeeRepository;
import com.workzenhr.modules.employees.infrastructure.GradeRepository;
import com.workzenhr.modules.employees.infrastructure.OfficeLocationRepository;
import com.workzenhr.modules.employees.infrastructure.TeamRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Organization entities (TS organization-create/-patch/-delete/-query):
 * departments, designations, teams, office locations, grades (V15). All
 * tenant-scoped; duplicate name/title per tenant (case-insensitive,
 * non-deleted) is rejected on create and on rename; referenced
 * employees/departments/grades must resolve inside the tenant. Department
 * {@code parentId} adds the hierarchy (V15): the parent must exist and the
 * new value must not be the department itself or one of its descendants
 * (circular guard mirroring the manager-cycle rule). Patch: null means no
 * change (Java record limitation, see EmployeePatchRequest note; pass an
 * empty string to move a department to the root). Delete is soft;
 * departments/designations/locations with assigned non-EXITED employees,
 * departments with child departments, and grades still linked to
 * designations cannot be deleted.
 *
 * <p>Facade only: transaction demarcation, tenant extraction and the
 * create/patch orchestration (validation order, mutation, save) stay here.
 * Department hierarchy/tree, grade decision rules and kind dispatch/listing/
 * mapping live in the package-private supports wired in the constructor
 * (plain objects, no Spring beans, no transactions of their own).
 */
@Service
@Transactional
public class OrganizationServiceImpl implements OrganizationService {

    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final TeamRepository teamRepository;
    private final OfficeLocationRepository locationRepository;
    private final EmployeeRepository employeeRepository;
    /** Null in legacy unit-test construction: grade reads return empty, grade writes reject. */
    private final GradeRepository gradeRepository;

    private final DepartmentHierarchySupport hierarchySupport;
    private final GradeSupport gradeSupport;
    private final OrganizationKindSupport kindSupport;

    /** Legacy/unit-test constructor: no grade repository. */
    public OrganizationServiceImpl(DepartmentRepository departmentRepository,
                                   DesignationRepository designationRepository,
                                   TeamRepository teamRepository,
                                   OfficeLocationRepository locationRepository,
                                   EmployeeRepository employeeRepository) {
        this(departmentRepository, designationRepository, teamRepository, locationRepository,
                employeeRepository, null);
    }

    @Autowired
    public OrganizationServiceImpl(DepartmentRepository departmentRepository,
                                   DesignationRepository designationRepository,
                                   TeamRepository teamRepository,
                                   OfficeLocationRepository locationRepository,
                                   EmployeeRepository employeeRepository,
                                   GradeRepository gradeRepository) {
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.teamRepository = teamRepository;
        this.locationRepository = locationRepository;
        this.employeeRepository = employeeRepository;
        this.gradeRepository = gradeRepository;
        this.hierarchySupport = new DepartmentHierarchySupport(departmentRepository, employeeRepository);
        this.gradeSupport = new GradeSupport(gradeRepository != null);
        this.kindSupport = new OrganizationKindSupport(departmentRepository, designationRepository,
                teamRepository, locationRepository, employeeRepository, gradeRepository,
                hierarchySupport, gradeSupport);
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizationResponse getOrganization(EmployeeActorContext ctx) {
        return kindSupport.getOrganization(EmployeeMappingSupport.tenantId(ctx));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepartmentTreeNodeDTO> getDepartmentTree(EmployeeActorContext ctx) {
        return hierarchySupport.departmentTree(EmployeeMappingSupport.tenantId(ctx));
    }

    @Override
    public DepartmentDTO createDepartment(EmployeeActorContext ctx, DepartmentCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Department details are required.");
        }
        String name = kindSupport.requireName(request.name());
        if (departmentRepository.existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, name)) {
            throw new BusinessException("A department with this name already exists.");
        }
        kindSupport.requireEmployeeIfPresent(tenantId, request.headEmployeeId());
        String parentId = EmployeeMappingSupport.blankToNull(request.parentId());
        hierarchySupport.requireDepartmentIfPresent(tenantId, parentId);
        hierarchySupport.assertNoDepartmentCycle(tenantId, null, parentId);

        Department department = new Department();
        department.setTenantId(tenantId);
        department.setName(name);
        department.setDescription(EmployeeMappingSupport.blankToNull(request.description()));
        department.setHeadEmployeeId(EmployeeMappingSupport.blankToNull(request.headEmployeeId()));
        department.setLocation(EmployeeMappingSupport.blankToNull(request.location()));
        department.setParentId(parentId);
        Instant now = Instant.now();
        department.setCreatedAt(now);
        department.setUpdatedAt(now);
        Department saved = departmentRepository.save(department);
        Department result = saved != null ? saved : department;
        return kindSupport.toDepartmentDTO(result, tenantId, kindSupport.departmentNames(tenantId), 0L);
    }

    @Override
    public DesignationDTO createDesignation(EmployeeActorContext ctx, DesignationCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Designation details are required.");
        }
        String title = kindSupport.requireName(request.title());
        if (designationRepository.existsByTenantIdAndTitleIgnoreCaseAndDeletedAtIsNull(tenantId, title)) {
            throw new BusinessException("A designation with this title already exists.");
        }
        hierarchySupport.requireDepartmentIfPresent(tenantId, request.departmentId());
        kindSupport.requireGradeIfPresent(tenantId, request.gradeId());

        Designation designation = new Designation();
        designation.setTenantId(tenantId);
        designation.setTitle(title);
        designation.setLevel(EmployeeMappingSupport.blankToNull(request.level()));
        designation.setDepartmentId(EmployeeMappingSupport.blankToNull(request.departmentId()));
        designation.setGradeId(EmployeeMappingSupport.blankToNull(request.gradeId()));
        Instant now = Instant.now();
        designation.setCreatedAt(now);
        designation.setUpdatedAt(now);
        Designation saved = designationRepository.save(designation);
        Designation result = saved != null ? saved : designation;
        return kindSupport.toDesignationDTO(result, tenantId, kindSupport.departmentNames(tenantId), kindSupport.gradeNames(tenantId), 0L);
    }

    @Override
    public TeamDTO createTeam(EmployeeActorContext ctx, TeamCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Team details are required.");
        }
        String name = kindSupport.requireName(request.name());
        if (teamRepository.existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, name)) {
            throw new BusinessException("A team with this name already exists.");
        }
        hierarchySupport.requireDepartmentIfPresent(tenantId, request.departmentId());
        kindSupport.requireEmployeeIfPresent(tenantId, request.leadEmployeeId());

        Team team = new Team();
        team.setTenantId(tenantId);
        team.setName(name);
        team.setDescription(EmployeeMappingSupport.blankToNull(request.description()));
        team.setDepartmentId(EmployeeMappingSupport.blankToNull(request.departmentId()));
        team.setLeadEmployeeId(EmployeeMappingSupport.blankToNull(request.leadEmployeeId()));
        Instant now = Instant.now();
        team.setCreatedAt(now);
        team.setUpdatedAt(now);
        Team saved = teamRepository.save(team);
        Team result = saved != null ? saved : team;
        return kindSupport.toTeamDTO(result, kindSupport.departmentName(tenantId, result.getDepartmentId()),
                kindSupport.employeeName(tenantId, result.getLeadEmployeeId()));
    }

    @Override
    public LocationDTO createLocation(EmployeeActorContext ctx, LocationCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Location details are required.");
        }
        String name = kindSupport.requireName(request.name());
        if (locationRepository.existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, name)) {
            throw new BusinessException("A location with this name already exists.");
        }
        OfficeLocation location = new OfficeLocation();
        location.setTenantId(tenantId);
        location.setName(name);
        location.setCity(EmployeeMappingSupport.blankToNull(request.city()));
        location.setAddress(EmployeeMappingSupport.blankToNull(request.address()));
        location.setIsHQ(request.isHQ() == null ? Boolean.FALSE : request.isHQ());
        Instant now = Instant.now();
        location.setCreatedAt(now);
        location.setUpdatedAt(now);
        OfficeLocation saved = locationRepository.save(location);
        return kindSupport.toLocationDTO(saved != null ? saved : location);
    }

    @Override
    public GradeDTO createGrade(EmployeeActorContext ctx, GradeCreateRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("Grade details are required.");
        }
        gradeSupport.requireAvailable();
        String name = kindSupport.requireName(request.name());
        gradeSupport.assertNoDuplicate(gradeRepository.existsByTenantIdAndNameIgnoreCaseAndDeletedAtIsNull(tenantId, name));
        gradeSupport.assertLevelInRange(request.level());
        Grade grade = new Grade();
        grade.setTenantId(tenantId);
        grade.setName(name);
        grade.setLevel(request.level());
        grade.setDescription(EmployeeMappingSupport.blankToNull(request.description()));
        Instant now = Instant.now();
        grade.setCreatedAt(now);
        grade.setUpdatedAt(now);
        Grade saved = gradeRepository.save(grade);
        return kindSupport.toGradeDTO(saved != null ? saved : grade);
    }

    @Override
    public DepartmentDTO patchDepartment(EmployeeActorContext ctx, String id, DepartmentPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        Department department = kindSupport.requireDepartment(tenantId, id);
        if (request.name() != null) {
            String name = kindSupport.requireName(request.name());
            if (departmentRepository.existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(tenantId, name, department.getId())) {
                throw new BusinessException("A department with this name already exists.");
            }
            department.setName(name);
        }
        if (request.description() != null) department.setDescription(EmployeeMappingSupport.blankToNull(request.description()));
        if (request.headEmployeeId() != null) {
            kindSupport.requireEmployeeIfPresent(tenantId, request.headEmployeeId());
            department.setHeadEmployeeId(EmployeeMappingSupport.blankToNull(request.headEmployeeId()));
        }
        if (request.location() != null) department.setLocation(EmployeeMappingSupport.blankToNull(request.location()));
        if (request.parentId() != null) {
            // Empty string moves the department to the root (null = no change).
            String parentId = EmployeeMappingSupport.blankToNull(request.parentId());
            hierarchySupport.requireDepartmentIfPresent(tenantId, parentId);
            hierarchySupport.assertNoDepartmentCycle(tenantId, department.getId(), parentId);
            department.setParentId(parentId);
        }
        department.setUpdatedAt(Instant.now());
        Department saved = departmentRepository.save(department);
        Department result = saved != null ? saved : department;
        long count = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDepartmentId(tenantId, "EXITED", result.getId());
        return kindSupport.toDepartmentDTO(result, tenantId, kindSupport.departmentNames(tenantId), count);
    }

    @Override
    public DesignationDTO patchDesignation(EmployeeActorContext ctx, String id, DesignationPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        Designation designation = kindSupport.requireDesignation(tenantId, id);
        if (request.title() != null) {
            String title = kindSupport.requireName(request.title());
            if (designationRepository.existsByTenantIdAndTitleIgnoreCaseAndIdNotAndDeletedAtIsNull(tenantId, title, designation.getId())) {
                throw new BusinessException("A designation with this title already exists.");
            }
            designation.setTitle(title);
        }
        if (request.level() != null) designation.setLevel(EmployeeMappingSupport.blankToNull(request.level()));
        if (request.departmentId() != null) {
            hierarchySupport.requireDepartmentIfPresent(tenantId, request.departmentId());
            designation.setDepartmentId(EmployeeMappingSupport.blankToNull(request.departmentId()));
        }
        if (request.gradeId() != null) {
            kindSupport.requireGradeIfPresent(tenantId, request.gradeId());
            designation.setGradeId(EmployeeMappingSupport.blankToNull(request.gradeId()));
        }
        designation.setUpdatedAt(Instant.now());
        Designation saved = designationRepository.save(designation);
        Designation result = saved != null ? saved : designation;
        long count = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDesignationId(tenantId, "EXITED", result.getId());
        return kindSupport.toDesignationDTO(result, tenantId, kindSupport.departmentNames(tenantId), kindSupport.gradeNames(tenantId), count);
    }

    @Override
    public TeamDTO patchTeam(EmployeeActorContext ctx, String id, TeamPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        Team team = kindSupport.requireTeam(tenantId, id);
        if (request.name() != null) {
            String name = kindSupport.requireName(request.name());
            if (teamRepository.existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(tenantId, name, team.getId())) {
                throw new BusinessException("A team with this name already exists.");
            }
            team.setName(name);
        }
        if (request.description() != null) team.setDescription(EmployeeMappingSupport.blankToNull(request.description()));
        if (request.departmentId() != null) {
            hierarchySupport.requireDepartmentIfPresent(tenantId, request.departmentId());
            team.setDepartmentId(EmployeeMappingSupport.blankToNull(request.departmentId()));
        }
        if (request.leadEmployeeId() != null) {
            kindSupport.requireEmployeeIfPresent(tenantId, request.leadEmployeeId());
            team.setLeadEmployeeId(EmployeeMappingSupport.blankToNull(request.leadEmployeeId()));
        }
        team.setUpdatedAt(Instant.now());
        Team saved = teamRepository.save(team);
        Team result = saved != null ? saved : team;
        return kindSupport.toTeamDTO(result, kindSupport.departmentName(tenantId, result.getDepartmentId()),
                kindSupport.employeeName(tenantId, result.getLeadEmployeeId()));
    }

    @Override
    public LocationDTO patchLocation(EmployeeActorContext ctx, String id, LocationPatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        OfficeLocation location = kindSupport.requireLocation(tenantId, id);
        if (request.name() != null) {
            String name = kindSupport.requireName(request.name());
            if (locationRepository.existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(tenantId, name, location.getId())) {
                throw new BusinessException("A location with this name already exists.");
            }
            location.setName(name);
        }
        if (request.city() != null) location.setCity(EmployeeMappingSupport.blankToNull(request.city()));
        if (request.address() != null) location.setAddress(EmployeeMappingSupport.blankToNull(request.address()));
        if (request.isHQ() != null) location.setIsHQ(request.isHQ());
        location.setUpdatedAt(Instant.now());
        OfficeLocation saved = locationRepository.save(location);
        return kindSupport.toLocationDTO(saved != null ? saved : location);
    }

    @Override
    public GradeDTO patchGrade(EmployeeActorContext ctx, String id, GradePatchRequest request) {
        String tenantId = EmployeeMappingSupport.tenantId(ctx);
        if (request == null) {
            throw new BusinessException("No changes supplied.");
        }
        gradeSupport.requireAvailable();
        Grade grade = kindSupport.requireGrade(tenantId, id);
        if (request.name() != null) {
            String name = kindSupport.requireName(request.name());
            gradeSupport.assertNoDuplicate(gradeRepository.existsByTenantIdAndNameIgnoreCaseAndIdNotAndDeletedAtIsNull(tenantId, name, grade.getId()));
            grade.setName(name);
        }
        if (request.level() != null) {
            gradeSupport.assertLevelInRange(request.level());
            grade.setLevel(request.level());
        }
        if (request.description() != null) {
            grade.setDescription(EmployeeMappingSupport.blankToNull(request.description()));
        }
        grade.setUpdatedAt(Instant.now());
        Grade saved = gradeRepository.save(grade);
        return kindSupport.toGradeDTO(saved != null ? saved : grade);
    }

    @Override
    public OrganizationDeleteResponse deleteOrganizationEntity(EmployeeActorContext ctx, String kind, String id) {
        return kindSupport.deleteOrganizationEntity(EmployeeMappingSupport.tenantId(ctx), kind, id);
    }
}
