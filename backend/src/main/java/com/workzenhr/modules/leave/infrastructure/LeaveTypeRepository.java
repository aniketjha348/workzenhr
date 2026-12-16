package com.workzenhr.modules.leave.infrastructure;

import com.workzenhr.modules.leave.domain.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Port of {@code repositories/leave-type.repository.server.ts}
 * (list = non-deleted in tenant, by name; find by id+tenant, non-deleted).
 */
public interface LeaveTypeRepository extends JpaRepository<LeaveType, String> {

    List<LeaveType> findByTenantIdAndDeletedAtIsNullOrderByNameAsc(String tenantId);

    Optional<LeaveType> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** Guards the @@unique([tenantId, name]) constraint. */
    Optional<LeaveType> findByTenantIdAndName(String tenantId, String name);

    /**
     * Accrual posting population of types (TS daily-ops: MONTHLY +
     * ANNIVERSARY, non-deleted). Added for LeaveAccrualServiceImpl.
     */
    List<LeaveType> findByTenantIdAndAccrualModelInAndDeletedAtIsNullOrderByNameAsc(
            String tenantId, java.util.Collection<String> accrualModels);
}
