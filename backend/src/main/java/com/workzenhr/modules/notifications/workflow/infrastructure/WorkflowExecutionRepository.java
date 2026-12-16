package com.workzenhr.modules.notifications.workflow.infrastructure;

import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecution;
import com.workzenhr.modules.notifications.workflow.domain.WorkflowExecutionStatus;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkflowExecutionRepository extends JpaRepository<WorkflowExecution, String> {

    /** Recent executions of one tenant, newest first (admin audit read). */
    List<WorkflowExecution> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);

    /** Recent executions of one tenant + rule, newest first (Wave T4 filter). */
    List<WorkflowExecution> findByTenantIdAndRuleIdOrderByCreatedAtDesc(
            String tenantId, String ruleId, Pageable pageable);

    /** Recent executions of one tenant + status, newest first (Wave T4 filter). */
    List<WorkflowExecution> findByTenantIdAndStatusOrderByCreatedAtDesc(
            String tenantId, WorkflowExecutionStatus status, Pageable pageable);

    /** Recent executions of one tenant + rule + status, newest first (Wave T4 filter). */
    List<WorkflowExecution> findByTenantIdAndRuleIdAndStatusOrderByCreatedAtDesc(
            String tenantId, String ruleId, WorkflowExecutionStatus status, Pageable pageable);
}
