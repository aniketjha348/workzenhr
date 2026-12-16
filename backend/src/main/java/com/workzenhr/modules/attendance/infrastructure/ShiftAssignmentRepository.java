package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.ShiftAssignment;
import com.workzenhr.modules.attendance.domain.ShiftAssignmentSourceType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Spring Data repository for {@link ShiftAssignment} (V13). Tenant is a
 * mandatory predicate on every method. The resolver reads all rows for one
 * (sourceType, sourceIds) group and filters the effective window in Java, so
 * the precedence/tie-break rules stay unit-testable; assignment volumes per
 * source are small by construction.
 */
public interface ShiftAssignmentRepository
        extends JpaRepository<ShiftAssignment, String>, JpaSpecificationExecutor<ShiftAssignment> {

    Optional<ShiftAssignment> findByIdAndTenantId(String id, String tenantId);

    /** All rows for a source tier (any of the ids), latest effective_from / created_at first. */
    List<ShiftAssignment> findByTenantIdAndSourceTypeAndSourceIdInOrderByEffectiveFromDescCreatedAtDesc(
            String tenantId, ShiftAssignmentSourceType sourceType, Collection<String> sourceIds);
}
