package com.workzenhr.modules.approvals.application;

/**
 * How a single approval level is satisfied.
 *
 * <ul>
 *   <li>{@code SINGLE} (default) — one approver decides the level. This is the
 *       pre-existing sequential behaviour, so workflows stored before modes
 *       existed keep working unchanged.</li>
 *   <li>{@code ANY_ONE} — the level has several approvers; the first decision
 *       completes it. A rejection from any approver rejects the level.</li>
 *   <li>{@code ALL} — every approver is required; one rejection rejects the
 *       level and skips the remaining approvers.</li>
 * </ul>
 */
public enum ApprovalMode {
    SINGLE,
    ANY_ONE,
    ALL;

    static ApprovalMode orDefault(ApprovalMode mode) {
        return mode == null ? SINGLE : mode;
    }

    boolean isParallel() {
        return this == ANY_ONE || this == ALL;
    }
}
