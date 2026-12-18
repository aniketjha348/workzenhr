package com.workzenhr.modules.approvals.application;

import com.workzenhr.modules.approvals.domain.ApprovalDelegation;
import com.workzenhr.modules.approvals.domain.ApprovalModule;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Out-of-office delegation of approval decisions (issue #111): a manager hands
 * their queue to a delegate for a bounded window, both sides see a banner, and
 * the chain engine lets the delegate record the decision.
 *
 * <p>Honest limit: the delegate still passes the owning module's own approver
 * gate before the chain is reached (e.g. leave requires {@code leave:approve}),
 * so delegation widens <em>whose</em> inbox a step appears in, not what the
 * delegate is allowed to do.
 */
public interface ApprovalDelegationService {

    /** My outgoing + incoming delegations (active, upcoming and past). */
    ApprovalDelegationListResponse listDelegations(String tenantId, String userId);

    /** Delegate picker users (self excluded) + module scopes. */
    ApprovalDelegationOptions delegationOptions(String tenantId, String userId);

    /** Create a handover; validates delegate, window (end after start, future end, max 90 days) and overlap. */
    ApprovalDelegationRow createDelegation(String tenantId, String actorUserId, String actorEmail,
                                           CreateApprovalDelegationRequest request);

    /** Revoke one of my handovers (soft stamp; idempotent). */
    ApprovalDelegationDeleteResponse revokeDelegation(String tenantId, String id, String actorUserId);

    /** Delegations to {@code userId} whose window contains {@code at}. */
    List<ApprovalDelegation> activeIncoming(String tenantId, String userId, LocalDateTime at);

    /** Delegations from {@code userId} whose window contains {@code at}. */
    List<ApprovalDelegation> activeOutgoing(String tenantId, String userId, LocalDateTime at);

    /** True when {@code delegateUserId} may act for {@code approverUserId} on {@code module} at {@code at}. */
    boolean canActFor(String tenantId, String approverUserId, String delegateUserId,
                      ApprovalModule module, LocalDateTime at);
}
