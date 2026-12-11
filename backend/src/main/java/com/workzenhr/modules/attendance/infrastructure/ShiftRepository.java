package com.workzenhr.modules.attendance.infrastructure;

import com.workzenhr.modules.attendance.domain.Shift;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data repository for {@link Shift} (TS: shift.repository.server.ts).
 * Soft-deleted rows ({@code deletedAt} set) are invisible to every query here,
 * matching the TS repositories; tenant is a mandatory predicate.
 */
public interface ShiftRepository extends JpaRepository<Shift, String> {

    Optional<Shift> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** TS list order: default first, then name ascending. */
    List<Shift> findByTenantIdAndDeletedAtIsNullOrderByIsDefaultDescNameAsc(String tenantId);

    /** The tenant's single default shift (invariant enforced by ShiftServiceImpl), if any. */
    Optional<Shift> findFirstByTenantIdAndDeletedAtIsNullAndIsDefault(String tenantId, Boolean isDefault);

    long countByTenantIdAndDeletedAtIsNull(String tenantId);

    /** Oldest-first remaining shifts for promote-on-delete (TS orderBy createdAt asc). */
    List<Shift> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtAsc(String tenantId);

    /** TS partial unique index (tenantId, name) WHERE deletedAt IS NULL, pre-checked in the service. */
    boolean existsByTenantIdAndNameAndDeletedAtIsNull(String tenantId, String name);
}
