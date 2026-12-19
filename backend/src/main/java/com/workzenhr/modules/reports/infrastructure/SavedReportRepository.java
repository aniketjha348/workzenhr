package com.workzenhr.modules.reports.infrastructure;

import com.workzenhr.modules.reports.domain.SavedReport;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Saved-report persistence (issue #114). Visibility filtering (creator,
 * shared role, owner) happens in the service so the rules stay in one place
 * and remain unit-testable without a database.
 */
public interface SavedReportRepository extends JpaRepository<SavedReport, String> {

    Optional<SavedReport> findByIdAndTenantId(String id, String tenantId);

    List<SavedReport> findByTenantIdOrderByPinnedDescUpdatedAtDesc(String tenantId);

    boolean existsByTenantIdAndNameIgnoreCase(String tenantId, String name);
}
