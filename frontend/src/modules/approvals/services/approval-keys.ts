// WorkZen HR — Approvals query keys (single source of truth).
// Values stay byte-identical to the pre-extraction literals so any existing
// invalidation (ApprovalsInbox's `["approvals-inbox"]`) still matches.
export const approvalKeys = {
  inbox: () => ["approvals-inbox"] as const,
  workflows: () => ["approval-workflows"] as const,
  approvers: () => ["approval-approvers"] as const,
  delegations: () => ["approval-delegations"] as const,
  delegationOptions: () => ["approval-delegation-options"] as const,
} as const;
