// WorkZen HR — approval chain primitives (pure, client-safe).
//
// Shared by the server engine (approvals.ts), the workflow editor UI and
// unit tests. Zoho People parity: up to 5 levels, each level optionally
// gated by criteria (leave type, days, department, amount).

export const APPROVAL_MODULES = [
  "LEAVE",
  "WFH",
  "ATTENDANCE_CORRECTION",
  "EXPENSE",
  "LETTER",
  "EXIT",
  "EMPLOYEE_PROFILE",
] as const;
export type ApprovalModule = (typeof APPROVAL_MODULES)[number];

export const MODULE_LABELS: Record<ApprovalModule, string> = {
  LEAVE: "Leave requests",
  WFH: "Work from home requests",
  ATTENDANCE_CORRECTION: "Attendance corrections",
  EXPENSE: "Expense claims",
  LETTER: "Letter requests",
  EXIT: "Exit / offboarding",
  EMPLOYEE_PROFILE: "Employee profile changes",
};

export const APPROVER_TYPES = ["MANAGER", "ROLE", "USER"] as const;
export type ApproverType = (typeof APPROVER_TYPES)[number];

export const MAX_APPROVAL_LEVELS = 5; // Zoho People parity: up to 5 levels

/** Modules whose routes consume approval chains end-to-end today. LEAVE,
 *  EXPENSE and ATTENDANCE_CORRECTION are wired on the Java backend too
 *  (`platform.tenant.ApprovalChainPort`): the routes start the chain on submit
 *  and finalise only when the chain finishes. Extend as letter/exit wiring
 *  lands. */
export const WIRED_APPROVAL_MODULES: ApprovalModule[] = [
  "LEAVE",
  "WFH",
  "EXPENSE",
  "ATTENDANCE_CORRECTION",
  "EMPLOYEE_PROFILE",
];

export interface ApprovalLevelCriteria {
  leaveTypeIds?: string[];
  minDays?: number;
  maxDays?: number;
  departmentIds?: string[];
  minAmount?: number;
  maxAmount?: number;
}

export interface ApprovalLevel {
  order: number;
  approverType: ApproverType;
  approverRole?: string;
  approverUserId?: string;
  managerDepth?: number;
  label?: string;
  criteria?: ApprovalLevelCriteria;
}

export interface ApprovalContext {
  days?: number;
  leaveTypeId?: string;
  departmentId?: string | null;
  amount?: number;
}

/** Parse stored JSON defensively; malformed config degrades to no chain. */
export function parseLevels(json: string | null | undefined): ApprovalLevel[] {
  if (!json) return [];
  try {
    const parsed = JSON.parse(json);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((l): l is ApprovalLevel => l && typeof l === "object" && APPROVER_TYPES.includes(l.approverType))
      .map((l, i) => ({ ...l, order: typeof l.order === "number" ? l.order : i + 1 }))
      .sort((a, b) => a.order - b.order)
      .slice(0, MAX_APPROVAL_LEVELS);
  } catch {
    return [];
  }
}

/** Validate an incoming level list from the workflow editor. */
export function normalizeLevels(input: unknown): { levels: ApprovalLevel[]; errors: string[] } {
  const errors: string[] = [];
  if (!Array.isArray(input)) return { levels: [], errors: ["levels must be an array"] };
  if (input.length === 0) errors.push("a workflow needs at least one level");
  if (input.length > MAX_APPROVAL_LEVELS) errors.push(`at most ${MAX_APPROVAL_LEVELS} levels are supported`);
  const levels: ApprovalLevel[] = [];
  input.slice(0, MAX_APPROVAL_LEVELS).forEach((raw, i) => {
    if (!raw || typeof raw !== "object") {
      errors.push(`level ${i + 1}: invalid`);
      return;
    }
    const l = raw as ApprovalLevel;
    if (!APPROVER_TYPES.includes(l.approverType)) {
      errors.push(`level ${i + 1}: unknown approver type`);
      return;
    }
    if (l.approverType === "ROLE" && !l.approverRole) errors.push(`level ${i + 1}: role is required`);
    if (l.approverType === "USER" && !l.approverUserId) errors.push(`level ${i + 1}: user is required`);
    levels.push({
      order: i + 1,
      approverType: l.approverType,
      approverRole: l.approverRole || undefined,
      approverUserId: l.approverUserId || undefined,
      managerDepth: Math.min(5, Math.max(1, Number(l.managerDepth) || 1)),
      label: typeof l.label === "string" ? l.label.slice(0, 80) : undefined,
      criteria: l.criteria && typeof l.criteria === "object" ? l.criteria : undefined,
    });
  });
  return { levels, errors };
}

/** True when a level's optional criteria match this request. */
export function levelMatches(level: ApprovalLevel, ctx: ApprovalContext): boolean {
  const c = level.criteria;
  if (!c) return true;
  if (c.leaveTypeIds?.length && (!ctx.leaveTypeId || !c.leaveTypeIds.includes(ctx.leaveTypeId))) return false;
  if (typeof c.minDays === "number" && (ctx.days ?? 0) < c.minDays) return false;
  if (typeof c.maxDays === "number" && (ctx.days ?? 0) > c.maxDays) return false;
  if (c.departmentIds?.length && (!ctx.departmentId || !c.departmentIds.includes(ctx.departmentId))) return false;
  if (typeof c.minAmount === "number" && (ctx.amount ?? 0) < c.minAmount) return false;
  if (typeof c.maxAmount === "number" && (ctx.amount ?? 0) > c.maxAmount) return false;
  return true;
}

/** The step currently awaiting a decision (lowest pending level). */
export function currentStep<T extends { status: string; level: number }>(steps: T[]): T | null {
  return steps.filter((s) => s.status === "PENDING").sort((a, b) => a.level - b.level)[0] ?? null;
}

/** True when this user may decide the given step. */
export function actorCanAct(
  step: { status: string; approverUserId: string | null; approverRole: string | null },
  userId: string,
  role: string
): boolean {
  if (step.status !== "PENDING") return false;
  if (step.approverUserId) return step.approverUserId === userId;
  if (step.approverRole) return step.approverRole === role;
  return false;
}
