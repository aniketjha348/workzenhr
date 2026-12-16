// Lifecycle module DTOs (split from `@/lib/types` per plan §6 — the
// `Lifecycle` section moves here verbatim; `@/lib/types` is not edited in
// this wave and its copies are deleted when the types split lands in W23).

export interface HrTaskTemplateDTO {
  id: string;
  kind: string; // ONBOARDING | EXIT
  title: string;
  description: string | null;
  category: string; // HR | IT | ADMIN | FINANCE | MANAGER
  offsetDays: number;
  active: boolean;
}

export interface HrTaskDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  exitRecordId: string | null;
  kind: string; // ONBOARDING | EXIT
  templateId: string | null;
  title: string;
  description: string | null;
  category: string;
  status: string; // PENDING | IN_PROGRESS | DONE | BLOCKED
  dueDate: string | null;
  assigneeEmail: string | null;
  note: string | null;
  completedAt: string | null;
  completedBy: string | null;
  createdAt: string;
}

export interface ProbationDTO {
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  designationTitle: string | null;
  departmentName: string | null;
  joiningDate: string;
  probationMonths: number;
  probationEndDate: string; // joiningDate + probationMonths
  daysRemaining: number; // negative = overdue
  confirmed: boolean;
}

export interface ExitSettlement {
  earnedTillLwd: number;
  leaveEncashment: number;
  encashedDays: number;
  otherCredits: number;
  recoveries: number;
  statutoryDeductions: number;
  netPayable: number;
  currency: "INR";
}

export interface ExitRecordDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  designationTitle: string | null;
  departmentName: string | null;
  joiningDate: string;
  type: string; // RESIGNATION | TERMINATION | CONTRACT_END | RETIREMENT
  reason: string;
  noticeDate: string;
  lastWorkingDate: string;
  status: string; // INITIATED | IN_PROGRESS | SETTLED | CANCELLED
  settlement: ExitSettlement | null;
  initiatedBy: string;
  initiatedAt: string;
  settledAt: string | null;
  settledBy: string | null;
  notes: string | null;
  taskCounts?: { total: number; done: number };
}
