package com.workzenhr.modules.approvals.infrastructure;

import com.workzenhr.modules.approvals.domain.ApprovalModule;
import com.workzenhr.modules.approvals.domain.ApprovalWorkflow;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Port of the workflow queries in {@code approval.repository.server.ts}
 * ({@code listApprovalWorkflows}, {@code findApprovalWorkflowById},
 * active-workflow lookup used by {@code startApprovalChain}).
 */
public interface ApprovalWorkflowRepository extends JpaRepository<ApprovalWorkflow, String> {

    List<ApprovalWorkflow> findByTenantIdAndDeletedAtIsNullOrderByModuleAscCreatedAtAsc(String tenantId);

    Optional<ApprovalWorkflow> findByIdAndTenantIdAndDeletedAtIsNull(String id, String tenantId);

    List<ApprovalWorkflow> findByTenantIdAndModuleAndIsActiveTrueAndDeletedAtIsNullOrderByCreatedAtAsc(
            String tenantId, ApprovalModule module);
}
