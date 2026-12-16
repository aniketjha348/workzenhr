package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.OfficeLocation;
import com.workzenhr.platform.tenant.OrgDefaultsPort;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Employees-owned adapter for {@link OrgDefaultsPort}: one department, one
 * designation and one office location for a brand-new workspace.
 *
 * <p>Idempotent and non-destructive: each kind returns the first existing live
 * row when the tenant already has one, so an operator who configured the org
 * first (or a replay) never gets duplicates.
 */
@Component
public class OrgDefaultsPortAdapter implements OrgDefaultsPort {

    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final OfficeLocationRepository officeLocationRepository;

    public OrgDefaultsPortAdapter(DepartmentRepository departmentRepository,
                                  DesignationRepository designationRepository,
                                  OfficeLocationRepository officeLocationRepository) {
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.officeLocationRepository = officeLocationRepository;
    }

    @Override
    @Transactional
    public OrgDefaults seedDefaults(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return new OrgDefaults(null, null, null);
        }
        Instant now = Instant.now();

        List<Department> departments = departmentRepository
                .findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        Department department;
        if (departments.isEmpty()) {
            department = new Department();
            department.setTenantId(tenantId);
            department.setName("General");
            department.setDescription("Default department created with the workspace.");
            department.setCreatedAt(now);
            department.setUpdatedAt(now);
            department = departmentRepository.save(department);
        } else {
            department = departments.get(0);
        }

        List<Designation> designations = designationRepository
                .findByTenantIdAndDeletedAtIsNullOrderByTitleAsc(tenantId);
        Designation designation;
        if (designations.isEmpty()) {
            designation = new Designation();
            designation.setTenantId(tenantId);
            designation.setTitle("Employee");
            designation.setDepartmentId(department.getId());
            designation.setCreatedAt(now);
            designation.setUpdatedAt(now);
            designation = designationRepository.save(designation);
        } else {
            designation = designations.get(0);
        }

        List<OfficeLocation> locations = officeLocationRepository
                .findByTenantIdAndDeletedAtIsNullOrderByNameAsc(tenantId);
        OfficeLocation location;
        if (locations.isEmpty()) {
            location = new OfficeLocation();
            location.setTenantId(tenantId);
            location.setName("Head Office");
            location.setIsHQ(Boolean.TRUE);
            location.setCreatedAt(now);
            location.setUpdatedAt(now);
            location = officeLocationRepository.save(location);
        } else {
            location = locations.get(0);
        }

        return new OrgDefaults(department.getId(), designation.getId(), location.getId());
    }
}
