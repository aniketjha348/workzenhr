package com.workzenhr.modules.employees.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Employee;
import com.workzenhr.platform.tenant.EmployeeDirectoryPort;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class EmployeeDirectoryPortAdapterGreetingTest {

    private static final String TENANT = "tenant-1";

    private static Employee employee(String id, String name, String dob, String joining, String status) {
        Employee employee = new Employee();
        employee.setId(id);
        employee.setTenantId(TENANT);
        employee.setEmployeeCode("E-" + id);
        employee.setFirstName(name);
        employee.setLastName("Test");
        employee.setDateOfBirth(dob);
        employee.setJoiningDate(joining);
        employee.setEmploymentStatus(status);
        return employee;
    }

    @Test
    void listsTodaysBirthdaysAndUpcomingAnniversariesWithinWindow() {
        EmployeeRepository repository = mock(EmployeeRepository.class);
        DepartmentRepository departments = mock(DepartmentRepository.class);
        when(repository.findByTenantIdAndDeletedAtIsNullOrderByFirstNameAscLastNameAsc(TENANT))
                .thenReturn(List.of(
                        employee("e1", "Ada", "1996-12-19", "2020-12-25", "ACTIVE"),
                        employee("e2", "Exited", "1990-12-19", "2018-12-20", "EXITED"),
                        employee("e3", "Far", "1990-01-10", "2019-01-10", "ACTIVE")));
        EmployeeDirectoryPortAdapter adapter = new EmployeeDirectoryPortAdapter(repository, departments);

        List<EmployeeDirectoryPort.EmployeeGreeting> rows =
                adapter.upcomingGreetings(TENANT, LocalDate.of(2026, 12, 19), 14);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).isEqualTo(new EmployeeDirectoryPort.EmployeeGreeting(
                "e1", "Ada Test", "BIRTHDAY", "2026-12-19", 30, true));
        assertThat(rows.get(1)).isEqualTo(new EmployeeDirectoryPort.EmployeeGreeting(
                "e1", "Ada Test", "ANNIVERSARY", "2026-12-25", 6, false));
    }
}
