package com.workzenhr.modules.approvals.infrastructure;

import com.workzenhr.modules.approvals.domain.ApprovalDelegation;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Delegation queries for the out-of-office handover (issue #111). Active-window
 * filtering happens in the service with {@link ApprovalDelegation#isActiveAt}
 * so the "now" clock stays injectable and testable.
 */
public interface ApprovalDelegationRepository extends JpaRepository<ApprovalDelegation, String> {

    Optional<ApprovalDelegation> findByIdAndTenantId(String id, String tenantId);

    List<ApprovalDelegation> findByTenantIdAndDelegatorUserIdAndRevokedAtIsNullOrderByStartsAtAsc(
            String tenantId, String delegatorUserId);

    List<ApprovalDelegation> findByTenantIdAndDelegateUserIdAndRevokedAtIsNullOrderByStartsAtAsc(
            String tenantId, String delegateUserId);
}
