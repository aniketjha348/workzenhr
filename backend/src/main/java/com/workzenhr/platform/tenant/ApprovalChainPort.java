package com.workzenhr.platform.tenant;

import java.math.BigDecimal;

/**
 * Foundation contract between a request-owning module (leave today) and the
 * approvals engine. Lives in the tenant foundation because modules must not
 * import each other (ArchUnit); the adapter lives in approvals infrastructure
 * and shares the caller's transaction, so a chain write commits or rolls back
 * with the request.
 *
 * <p>Semantics the engine owns: materialise the active workflow's levels
 * (criteria-matched), enforce that only the current step's approver may act,
 * collapse parallel levels, and report whether the chain continues or is
 * finished. The caller owns the business entity (leave status, balances,
 * notifications) and only finalises when the engine says APPROVED/REJECTED.
 *
 * <p>No chain configured = {@code start()} reports {@code started=false} and
 * {@code hasChain()} is false, so request routes keep their pre-approval-engine
 * behaviour exactly.
 */
public interface ApprovalChainPort {

    /** Engine outcome for one decision. {@code NONE} = no materialised chain. */
    enum Outcome {
        CONTINUE,
        APPROVED,
        REJECTED,
        NONE
    }

    /** Facts used to materialise the chain (criteria matching). */
    record StartRequest(
            String tenantId,
            String module,
            String entityType,
            String entityId,
            String employeeId,
            BigDecimal days,
            String leaveTypeId,
            String departmentId) {
    }

    /** {@code currentLevel} is the level awaiting a decision (null when the chain is empty). */
    record StartResult(boolean started, Integer currentLevel, Integer nextLevel) {
    }

    /** One approver decision to record on the entity's current pending step. */
    record DecisionRequest(
            String tenantId,
            String entityType,
            String entityId,
            String actorUserId,
            String actorEmail,
            String actorRole,
            String action,
            String note) {
    }

    /** Outcome plus the next level awaiting a decision (null when finished). */
    record DecisionResult(Outcome outcome, Integer nextLevel) {
    }

    /** Materialises the chain for a new request (no-op when no workflow is active). */
    StartResult start(StartRequest request);

    /** True when this entity already has materialised steps. */
    boolean hasChain(String tenantId, String entityType, String entityId);

    /**
     * Records {@code action} ("approve" | "reject") on the current step.
     * Throws the engine's business errors unchanged (wrong actor, already
     * decided, earlier level pending).
     */
    DecisionResult decide(DecisionRequest request);

    /** Cancels pending steps (requester cancelled) — steps become SKIPPED. */
    void cancel(String tenantId, String entityType, String entityId);
}
