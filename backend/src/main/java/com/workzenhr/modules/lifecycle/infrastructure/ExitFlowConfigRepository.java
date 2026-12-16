package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.ExitFlowConfig;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Exit-flow configs: tenant-scoped CRUD + single-active-per-type resolution. */
public interface ExitFlowConfigRepository extends JpaRepository<ExitFlowConfig, String> {

    List<ExitFlowConfig> findByTenantIdAndDeletedAtIsNullOrderByExitTypeAscNameAsc(String tenantId);

    Optional<ExitFlowConfig> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** Active flows for one exit type (service enforces at most one active). */
    List<ExitFlowConfig> findByTenantIdAndExitTypeAndIsActiveTrueAndDeletedAtIsNull(String tenantId, String exitType);
}
