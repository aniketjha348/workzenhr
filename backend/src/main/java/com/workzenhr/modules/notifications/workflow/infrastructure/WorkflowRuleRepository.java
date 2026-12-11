package com.workzenhr.modules.notifications.workflow.infrastructure;

import com.workzenhr.modules.notifications.workflow.domain.WorkflowRule;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowRuleRepository extends JpaRepository<WorkflowRule, String> {

    /** Admin list: live (not soft-deleted) rules of one tenant, newest first. */
    List<WorkflowRule> findByTenantIdAndDeletedAtIsNullOrderByCreatedAtDesc(String tenantId);

    /** Tenant-scoped lookup: a foreign or soft-deleted rule id resolves to empty (404). */
    Optional<WorkflowRule> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    /** Engine source: enabled, live rules of one tenant matching one event type. */
    List<WorkflowRule> findByTenantIdAndEventTypeAndEnabledTrueAndDeletedAtIsNull(
            String tenantId, String eventType);
}
