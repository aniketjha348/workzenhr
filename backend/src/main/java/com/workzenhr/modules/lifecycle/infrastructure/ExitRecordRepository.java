package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.ExitRecord;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Port of {@code repositories/exit.repository.server.ts}. */
public interface ExitRecordRepository extends JpaRepository<ExitRecord, String> {

    /** listExitRecords: newest first; TS caps at take: 100 — caller passes Pageable.ofSize(100). */
    List<ExitRecord> findByTenantIdOrderByInitiatedAtDesc(String tenantId, Pageable pageable);

    /** findActiveExit: an INITIATED / IN_PROGRESS exit already exists for the employee. */
    Optional<ExitRecord> findFirstByTenantIdAndEmployeeIdAndStatusIn(
            String tenantId, String employeeId, List<String> statuses);

    Optional<ExitRecord> findByIdAndTenantId(String id, String tenantId);

    /**
     * Bulk FINAL_SETTLEMENT scope (Wave S1): exits in the given statuses whose
     * {@code YYYY-MM-DD} last-working-date string falls in the inclusive
     * range (lexicographic order == chronological order for ISO dates).
     */
    List<ExitRecord> findByTenantIdAndStatusInAndLastWorkingDateBetweenOrderByLastWorkingDateAscEmployeeIdAsc(
            String tenantId, List<String> statuses, String fromInclusive, String toInclusive);
}
