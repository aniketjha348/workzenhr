// Approvals module DTOs — copied verbatim from the workflow editor / inbox
// UI (`pages/approvals-bits.tsx` + `pages/approvals-inbox.tsx`, plan §6/§8);
// the old page paths re-export these names via thin stubs until W23.

export interface WorkflowLevel {
  approverType: "MANAGER" | "ROLE" | "USER";
  approverRole?: string;
  approverUserId?: string;
  managerDepth?: number;
  label?: string;
}

export interface WorkflowRow {
  id: string;
  module: string;
  moduleLabel: string;
  name: string;
  description: string | null;
  levels: WorkflowLevel[];
  isActive: boolean;
}

export interface ApproverOptions {
  users: { id: string; email: string; role: string }[];
  roles: { value: string; label: string }[];
}

export interface InboxRow {
  id: string;
  module: string;
  entityType: string;
  entityId: string;
  level: number;
  createdAt: string;
  title: string;
  detail: string;
  link: string;
  /** Set when the row reached me through an out-of-office delegation. */
  delegatedFromEmail?: string | null;
}

/** Active handover shown as a banner in the Inbox. */
export interface InboxDelegation {
  id: string;
  fromEmail: string | null;
  toEmail: string | null;
  module: string | null;
  moduleLabel: string;
  note: string | null;
  startsAt: string;
  endsAt: string;
}

export interface InboxResponse {
  rows: InboxRow[];
  incomingDelegations: InboxDelegation[];
  outgoingDelegations: InboxDelegation[];
}

/** One configured delegation (outgoing or incoming) on the Approvals page. */
export interface ApprovalDelegationRow {
  id: string;
  delegatorUserId: string;
  delegatorEmail: string | null;
  delegateUserId: string;
  delegateEmail: string | null;
  module: string | null;
  moduleLabel: string;
  note: string | null;
  startsAt: string;
  endsAt: string;
  active: boolean;
  revokedAt: string | null;
}

export interface ApprovalDelegationList {
  outgoing: ApprovalDelegationRow[];
  incoming: ApprovalDelegationRow[];
}

export interface ApprovalDelegationOptions {
  users: { id: string; email: string; role: string }[];
  modules: { value: string; label: string }[];
}

export interface CreateApprovalDelegationInput {
  delegateUserId: string;
  module?: string | null;
  note?: string | null;
  startsAt?: string | null;
  endsAt: string;
}
