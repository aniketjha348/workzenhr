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
}
