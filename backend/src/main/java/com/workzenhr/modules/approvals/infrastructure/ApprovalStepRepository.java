package com.workzenhr.modules.approvals.infrastructure;

import com.workzenhr.modules.approvals.domain.ApprovalStep;
import com.workzenhr.modules.approvals.domain.ApprovalStepStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * APPROVAL-01: atomic compare-and-set claim of a PENDING step. Exactly one
     * concurrent decision can move the row; the loser gets 0 affected rows and
     * a 409 instead of overwriting the winner (rejection vs approval race).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ApprovalStep s set s.status = :newStatus, s.note = :note, "
            + "s.actedByEmail = :actorEmail, s.actedAt = :actedAt "
            + "where s.id = :id and s.tenantId = :tenantId and s.status = :expectedStatus")
    int claimDecision(@Param("id") String id,
                      @Param("tenantId") String tenantId,
                      @Param("expectedStatus") ApprovalStepStatus expectedStatus,
                      @Param("newStatus") ApprovalStepStatus newStatus,
                      @Param("note") String note,
                      @Param("actorEmail") String actorEmail,
                      @Param("actedAt") LocalDateTime actedAt);
}
