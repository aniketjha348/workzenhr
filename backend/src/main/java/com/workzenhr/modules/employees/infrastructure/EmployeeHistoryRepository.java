package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.EmployeeHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Spring Data port of the EmployeeHistory reads (append-only capture, V15). */
@Repository
public interface EmployeeHistoryRepository extends JpaRepository<EmployeeHistory, String> {

    List<EmployeeHistory> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(String tenantId, String employeeId);
}
