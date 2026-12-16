package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Spring Data port of the EmployeeEvent reads in {@code employee.repository.server.ts}. */
@Repository
public interface EmployeeEventRepository extends JpaRepository<EmployeeEvent, String> {

    /** Detail page: latest 20 events (service applies the Pageable limit). */
    List<EmployeeEvent> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(String tenantId, String employeeId);
}
