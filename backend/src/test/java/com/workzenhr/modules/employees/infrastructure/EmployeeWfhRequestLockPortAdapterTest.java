package com.workzenhr.modules.employees.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.workzenhr.modules.employees.domain.Employee;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EmployeeWfhRequestLockPortAdapterTest {

    @Mock
    private EmployeeRepository employeeRepository;

    @Test
    void locksOnlyTheLiveEmployeeInTheRequestedTenant() {
        Employee employee = new Employee();
        when(employeeRepository.lockForWfhRequest("tenant-a", "employee-a"))
                .thenReturn(Optional.of(employee));

        EmployeeWfhRequestLockPortAdapter adapter =
                new EmployeeWfhRequestLockPortAdapter(employeeRepository);

        assertThat(adapter.lockEmployeeForWfhRequest("tenant-a", "employee-a")).isTrue();
        verify(employeeRepository).lockForWfhRequest("tenant-a", "employee-a");
    }

    @Test
    void returnsFalseWhenEmployeeIsMissingOrCrossTenant() {
        when(employeeRepository.lockForWfhRequest("tenant-a", "employee-b"))
                .thenReturn(Optional.empty());

        EmployeeWfhRequestLockPortAdapter adapter =
                new EmployeeWfhRequestLockPortAdapter(employeeRepository);

        assertThat(adapter.lockEmployeeForWfhRequest("tenant-a", "employee-b")).isFalse();
        verify(employeeRepository).lockForWfhRequest("tenant-a", "employee-b");
    }

    @Test
    void doesNotQueryRepositoryForBlankIdentity() {
        EmployeeWfhRequestLockPortAdapter adapter =
                new EmployeeWfhRequestLockPortAdapter(employeeRepository);

        assertThat(adapter.lockEmployeeForWfhRequest(" ", "employee-a")).isFalse();
        assertThat(adapter.lockEmployeeForWfhRequest("tenant-a", null)).isFalse();
        verify(employeeRepository, never()).lockForWfhRequest(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
