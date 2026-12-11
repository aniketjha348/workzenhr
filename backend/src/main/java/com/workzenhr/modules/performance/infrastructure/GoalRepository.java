package com.workzenhr.modules.performance.infrastructure;

import com.workzenhr.modules.performance.domain.Goal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Port of {@code repositories/goal.repository.server.ts}. */
public interface GoalRepository extends JpaRepository<Goal, String> {

    Optional<Goal> findByIdAndTenantId(String id, String tenantId);

    Page<Goal> findByTenantId(String tenantId, Pageable pageable);

    Page<Goal> findByTenantIdAndQuarter(String tenantId, String quarter, Pageable pageable);

    Page<Goal> findByTenantIdAndEmployeeId(String tenantId, String employeeId, Pageable pageable);

    Page<Goal> findByTenantIdAndEmployeeIdAndQuarter(String tenantId, String employeeId, String quarter,
                                                     Pageable pageable);

    /** Overview "my goals" — every goal assigned to the caller, newest first. */
    List<Goal> findByTenantIdAndEmployeeIdOrderByCreatedAtDesc(String tenantId, String employeeId);
}
