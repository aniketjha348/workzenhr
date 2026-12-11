package com.workzenhr.modules.approvals.infrastructure;

import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Port of the step queries used by {@code approval.repository.server.ts}
 * ({@code listInboxSteps}) and the chain engine services
 * ({@code getChain}, {@code startApprovalChain}, {@code recordStepDecision}).
 */
public interface ApprovalStepRepository extends JpaRepository<ApprovalStep, String> {

    Optional<ApprovalStep> findByIdAndTenantId(String id, String tenantId);

    List<ApprovalStep> findByTenantIdAndEntityTypeAndEntityIdOrderByLevelAsc(
            String tenantId, String entityType, String entityId);

    Optional<ApprovalStep> findFirstByTenantIdAndEntityTypeAndEntityIdAndStatusOrderByLevelAsc(
            String tenantId, String entityType, String entityId, ApprovalStepStatus status);

    List<ApprovalStep> findByTenantIdAndWorkflowIdOrderByLevelAsc(String tenantId, String workflowId);

    List<ApprovalStep> findByTenantIdAndStatusAndApproverUserIdOrderByCreatedAtAsc(
            String tenantId, ApprovalStepStatus status, String approverUserId);

    List<ApprovalStep> findByTenantIdAndStatusAndApproverRoleOrderByCreatedAtAsc(
            String tenantId, ApprovalStepStatus status, String approverRole);
}
