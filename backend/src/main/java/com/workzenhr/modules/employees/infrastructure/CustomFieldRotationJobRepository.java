package com.workzenhr.modules.employees.infrastructure;

import com.workzenhr.modules.employees.domain.CustomFieldRotationJob;
import com.workzenhr.modules.employees.domain.CustomFieldRotationJobStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Spring Data port of the async rotation-job reads/writes (V36). The drain
 * claim takes a pessimistic write lock on the oldest due row so two
 * concurrent drains (prompt queue job vs daily ops, or two replicas) cannot
 * both rotate for the same job row: the second claim blocks on the row lock
 * held to the first drain's transaction end, then re-reads the terminal
 * state and finds no PENDING row.
 */
@Repository
public interface CustomFieldRotationJobRepository extends JpaRepository<CustomFieldRotationJob, String> {

    /** Status read (tenant-scoped 404: a foreign tenant's job is indistinguishable from missing). */
    Optional<CustomFieldRotationJob> findByIdAndTenantId(String id, String tenantId);

    /** Oldest due job of a tenant (FIFO drain source), claimed under a row lock. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CustomFieldRotationJob> findFirstByTenantIdAndStatusOrderByCreatedAtAsc(
            String tenantId, CustomFieldRotationJobStatus status);
}
