package com.workzenhr.modules.employees.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Department;
import com.workzenhr.modules.employees.domain.Designation;
import com.workzenhr.modules.employees.domain.OfficeLocation;
import com.workzenhr.platform.tenant.OrgDefaultsPort;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Org-structure seeding for a new workspace: one department, designation and
 * office location; never duplicates an existing set.
 */
class OrgDefaultsPortAdapterTest {

    private DepartmentRepository departmentRepository;
    private DesignationRepository designationRepository;
    private OfficeLocationRepository officeLocationRepository;
    private OrgDefaultsPortAdapter adapter;

    @BeforeEach
    void setUp() {
        departmentRepository = mock(DepartmentRepository.class);
        designationRepository = mock(DesignationRepository.class);
        officeLocationRepository = mock(OfficeLocationRepository.class);
        adapter = new OrgDefaultsPortAdapter(
                departmentRepository, designationRepository, officeLocationRepository);
        when(departmentRepository.save(any(Department.class))).thenAnswer(inv -> {
            Department department = inv.getArgument(0);
            department.setId("dept-1");
            return department;
        });
        when(designationRepository.save(any(Designation.class))).thenAnswer(inv -> {
            Designation designation = inv.getArgument(0);
            designation.setId("desig-1");
            return designation;
        });
        when(officeLocationRepository.save(any(OfficeLocation.class))).thenAnswer(inv -> {
            OfficeLocation location = inv.getArgument(0);
            location.setId("loc-1");
            return location;
        });
    }

    @Test
    void emptyTenantGetsGeneralEmployeeAndHeadOffice() {
        OrgDefaultsPort.OrgDefaults defaults = adapter.seedDefaults("t1");

        assertEquals("dept-1", defaults.departmentId());
        assertEquals("desig-1", defaults.designationId());
        assertEquals("loc-1", defaults.locationId());

        ArgumentCaptor<Department> department = ArgumentCaptor.forClass(Department.class);
        verify(departmentRepository).save(department.capture());
        assertEquals("General", department.getValue().getName());
        assertEquals("t1", department.getValue().getTenantId());

        ArgumentCaptor<Designation> designation = ArgumentCaptor.forClass(Designation.class);
        verify(designationRepository).save(designation.capture());
        assertEquals("Employee", designation.getValue().getTitle());
        assertEquals("dept-1", designation.getValue().getDepartmentId());

        ArgumentCaptor<OfficeLocation> location = ArgumentCaptor.forClass(OfficeLocation.class);
        verify(officeLocationRepository).save(location.capture());
        assertEquals("Head Office", location.getValue().getName());
        assertEquals(Boolean.TRUE, location.getValue().getIsHQ());
    }

    @Test
    void existingRowsAreReusedInsteadOfDuplicated() {
        Department department = new Department();
        department.setId("dept-existing");
        Designation designation = new Designation();
        designation.setId("desig-existing");
        OfficeLocation location = new OfficeLocation();
        location.setId("loc-existing");
        when(departmentRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("t1"))
                .thenReturn(List.of(department));
        when(designationRepository.findByTenantIdAndDeletedAtIsNullOrderByTitleAsc("t1"))
                .thenReturn(List.of(designation));
        when(officeLocationRepository.findByTenantIdAndDeletedAtIsNullOrderByNameAsc("t1"))
                .thenReturn(List.of(location));

        OrgDefaultsPort.OrgDefaults defaults = adapter.seedDefaults("t1");

        assertEquals("dept-existing", defaults.departmentId());
        assertEquals("desig-existing", defaults.designationId());
        assertEquals("loc-existing", defaults.locationId());
        verify(departmentRepository, never()).save(any());
        verify(designationRepository, never()).save(any());
        verify(officeLocationRepository, never()).save(any());
    }

    @Test
    void blankTenantReturnsNothing() {
        OrgDefaultsPort.OrgDefaults defaults = adapter.seedDefaults(" ");
        assertNull(defaults.departmentId());
        assertNull(defaults.designationId());
        assertNull(defaults.locationId());
        verify(departmentRepository, never()).save(any());
    }
}
