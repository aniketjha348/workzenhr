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

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-kind dispatch, listing and DTO mapping for {@link OrganizationServiceImpl}:
 * the kind whitelist/delete switch, the all-kinds listing, tenant-scoped
 * record lookups, joined-name resolution and per-kind DTO mapping. Instantiated
 * directly by the facade (not a Spring bean, no transaction demarcation), so
 * every lookup still runs on the facade's transaction thread inside its
 * transaction; create/patch orchestration and saves stay in the facade. Guard
 * ordering — notably department delete: employee-assignment before
 * child-department — is unchanged from the pre-split facade.
 */
final class OrganizationKindSupport {

    static final Set<String> KINDS = Set.of("departments", "designations", "teams", "locations", "grades");

    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final TeamRepository teamRepository;
    private final OfficeLocationRepository locationRepository;
    private final EmployeeRepository employeeRepository;
    /** Null in legacy unit-test construction: grade reads return empty, grade writes reject. */
    private final GradeRepository gradeRepository;
    private final DepartmentHierarchySupport hierarchySupport;
    private final GradeSupport gradeSupport;

    OrganizationKindSupport(DepartmentRepository departmentRepository,
                            DesignationRepository designationRepository,
                            TeamRepository teamRepository,
                            OfficeLocationRepository locationRepository,
                            EmployeeRepository employeeRepository,
                            GradeRepository gradeRepository,
                            DepartmentHierarchySupport hierarchySupport,
                            GradeSupport gradeSupport) {
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.teamRepository = teamRepository;
        this.locationRepository = locationRepository;
        this.employeeRepository = employeeRepository;
        this.gradeRepository = gradeRepository;
        this.hierarchySupport = hierarchySupport;
        this.gradeSupport = gradeSupport;
    }

    void requireKnownKind(String kind) {
        if (kind == null || !KINDS.contains(kind)) {
            throw new BusinessException("Unknown organization entity \"" + kind + "\".");
        }
    }

    OrganizationResponse getOrganization(String tenantId) {
        List<Department> departments = nullSafe(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId));
        List<Designation> designations = nullSafe(designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId));
        List<Team> teams = nullSafe(teamRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId));
        List<OfficeLocation> locations = nullSafe(locationRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId));

        Map<String, String> employeeNames = new HashMap<>();
        Map<String, String> deptNames = new HashMap<>();
        for (Department d : departments) {
            deptNames.put(d.getId(), d.getName());
        }

        List<DepartmentDTO> deptDtos = new ArrayList<>();
        for (Department d : departments) {
            long count = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDepartmentId(tenantId, "EXITED", d.getId());
            deptDtos.add(toDepartmentDTO(d, tenantId, deptNames, employeeNames, count));
        }
        Map<String, String> gradeNames = gradeNames(tenantId);
        List<DesignationDTO> desigDtos = new ArrayList<>();
        for (Designation d : designations) {
            long count = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDesignationId(tenantId, "EXITED", d.getId());
            desigDtos.add(toDesignationDTO(d, tenantId, deptNames, gradeNames, count));
        }
        List<TeamDTO> teamDtos = new ArrayList<>();
        for (Team t : teams) {
            teamDtos.add(toTeamDTO(t,
                    t.getDepartmentId() == null ? null : deptNames.get(t.getDepartmentId()),
                    employeeName(tenantId, t.getLeadEmployeeId(), employeeNames)));
        }
        List<LocationDTO> locationDtos = new ArrayList<>();
        for (OfficeLocation l : locations) {
            locationDtos.add(toLocationDTO(l));
        }
        List<GradeDTO> gradeDtos = new ArrayList<>();
        for (Grade g : grades(tenantId)) {
            gradeDtos.add(toGradeDTO(g));
        }
        return new OrganizationResponse(deptDtos, desigDtos, teamDtos, locationDtos, gradeDtos);
    }

    OrganizationDeleteResponse deleteOrganizationEntity(String tenantId, String kind, String id) {
        requireKnownKind(kind);
        Instant now = Instant.now();
        switch (kind) {
            case "departments" -> {
                Department department = requireDepartment(tenantId, id);
                long assigned = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDepartmentId(tenantId, "EXITED", id);
                if (assigned > 0) {
                    throw new BusinessException("This department still has employees assigned.");
                }
                hierarchySupport.requireNoChildDepartments(tenantId, id);
                department.setDeletedAt(now);
                department.setUpdatedAt(now);
                departmentRepository.save(department);
            }
            case "designations" -> {
                Designation designation = requireDesignation(tenantId, id);
                long assigned = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndDesignationId(tenantId, "EXITED", id);
                if (assigned > 0) {
                    throw new BusinessException("This designation is still assigned to employees.");
                }
                designation.setDeletedAt(now);
                designation.setUpdatedAt(now);
                designationRepository.save(designation);
            }
            case "teams" -> {
                Team team = requireTeam(tenantId, id);
                team.setDeletedAt(now);
                team.setUpdatedAt(now);
                teamRepository.save(team);
            }
            case "grades" -> {
                gradeSupport.requireAvailable();
                Grade grade = requireGrade(tenantId, id);
                long linked = designationRepository.countByTenantIdAndGradeIdAndDeletedAtIsNull(tenantId, id);
                gradeSupport.assertNotLinkedToDesignations(linked);
                grade.setDeletedAt(now);
                grade.setUpdatedAt(now);
                gradeRepository.save(grade);
            }
            default -> { // locations
                OfficeLocation location = requireLocation(tenantId, id);
                long assigned = employeeRepository.countByTenantIdAndDeletedAtIsNullAndEmploymentStatusNotAndLocationId(tenantId, "EXITED", id);
                if (assigned > 0) {
                    throw new BusinessException("This location is still assigned to employees.");
                }
                location.setDeletedAt(now);
                location.setUpdatedAt(now);
                locationRepository.save(location);
            }
        }
        return new OrganizationDeleteResponse(true);
    }

    // ---- lookups ----

    Department requireDepartment(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    Designation requireDesignation(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return designationRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    Team requireTeam(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return teamRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    OfficeLocation requireLocation(String tenantId, String id) {
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return locationRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    Grade requireGrade(String tenantId, String id) {
        gradeSupport.requireAvailable();
        if (id == null || id.isBlank()) {
            throw new BusinessException("Record not found.");
        }
        return gradeRepository.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId)
                .orElseThrow(() -> new BusinessException("Record not found."));
    }

    void requireEmployeeIfPresent(String tenantId, String employeeId) {
        String value = EmployeeMappingSupport.blankToNull(employeeId);
        if (value != null && employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(value, tenantId).isEmpty()) {
            throw new BusinessException("Employee not found.");
        }
    }

    void requireGradeIfPresent(String tenantId, String gradeId) {
        String value = EmployeeMappingSupport.blankToNull(gradeId);
        if (value == null) {
            return;
        }
        gradeSupport.requireAvailable();
        if (gradeRepository.findByIdAndTenantIdAndDeletedAtIsNull(value, tenantId).isEmpty()) {
            throw new BusinessException("Grade not found.");
        }
    }

    // ---- joined names ----

    String employeeName(String tenantId, String employeeId) {
        return employeeName(tenantId, employeeId, new HashMap<>());
    }

    String employeeName(String tenantId, String employeeId, Map<String, String> cache) {
        if (employeeId == null) {
            return null;
        }
        if (cache.containsKey(employeeId)) {
            return cache.get(employeeId);
        }
        String name = employeeRepository.findByIdAndTenantIdAndDeletedAtIsNull(employeeId, tenantId)
                .map(EmployeeMappingSupport::fullName).orElse(null);
        cache.put(employeeId, name);
        return name;
    }

    String departmentName(String tenantId, String departmentId) {
        if (departmentId == null) {
            return null;
        }
        return departmentRepository.findByIdAndTenantIdAndDeletedAtIsNull(departmentId, tenantId)
                .map(Department::getName).orElse(null);
    }

    Map<String, String> departmentNames(String tenantId) {
        Map<String, String> names = new HashMap<>();
        for (Department d : nullSafe(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId))) {
            if (d.getId() != null) {
                names.put(d.getId(), d.getName());
            }
        }
        return names;
    }

    List<Grade> grades(String tenantId) {
        if (gradeRepository == null) {
            return List.of();
        }
        return nullSafe(gradeRepository.findByTenantIdAndDeletedAtIsNullOrderByLevelAscNameAsc(tenantId));
    }

    Map<String, String> gradeNames(String tenantId) {
        Map<String, String> names = new HashMap<>();
        for (Grade g : grades(tenantId)) {
            if (g.getId() != null) {
                names.put(g.getId(), g.getName());
            }
        }
        return names;
    }

    // ---- DTO mapping ----

    DepartmentDTO toDepartmentDTO(Department d, String tenantId, Map<String, String> deptNames, long count) {
        return toDepartmentDTO(d, tenantId, deptNames, new HashMap<>(), count);
    }

    DepartmentDTO toDepartmentDTO(Department d, String tenantId, Map<String, String> deptNames,
                                  Map<String, String> employeeNames, long count) {
        return new DepartmentDTO(d.getId(), d.getName(), d.getDescription(), d.getHeadEmployeeId(),
                employeeName(tenantId, d.getHeadEmployeeId(), employeeNames), d.getLocation(), count,
                d.getParentId(), d.getParentId() == null ? null : deptNames.get(d.getParentId()));
    }

    DesignationDTO toDesignationDTO(Designation d, String tenantId,
                                    Map<String, String> deptNames, Map<String, String> gradeNames,
                                    long count) {
        return new DesignationDTO(d.getId(), d.getTitle(), d.getLevel(), d.getDepartmentId(),
                d.getDepartmentId() == null ? null : deptNames.get(d.getDepartmentId()), count,
                d.getGradeId(), d.getGradeId() == null ? null : gradeNames.get(d.getGradeId()));
    }

    TeamDTO toTeamDTO(Team t, String departmentName, String leadName) {
        return new TeamDTO(t.getId(), t.getName(), t.getDescription(), t.getDepartmentId(),
                departmentName, t.getLeadEmployeeId(), leadName);
    }

    GradeDTO toGradeDTO(Grade grade) {
        return new GradeDTO(grade.getId(), grade.getName(), grade.getLevel(), grade.getDescription());
    }

    LocationDTO toLocationDTO(OfficeLocation location) {
        return new LocationDTO(location.getId(), location.getName(), location.getCity(), location.getAddress(), location.getIsHQ());
    }

    static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new BusinessException("Name/title is required for this organization entity.");
        }
        return name.trim();
    }

    static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
