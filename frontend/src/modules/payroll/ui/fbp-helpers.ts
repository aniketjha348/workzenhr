// Payroll — FBP pure helpers, types and query keys.
// Extracted from FbpTab.tsx so the tab container stays under the component
// line budget and so the ESS card (EssFbpCard) can import the normalisers
// without pulling in the whole admin tab.
import { api } from "@/shared/middleware/client-api.client";
import { inr } from "@/shared/utils/format";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type {
  EmployeeFbpAllocationDTO,
  FbpPlanComponentInput,
  FbpPlanDTO,
  SalaryComponentDTO,
} from "@/modules/payroll/types";

export const EMPTY_PLANS: FbpPlanDTO[] = [];
export const EMPTY_COMPONENTS: SalaryComponentDTO[] = [];
export const EMPTY_ALLOCATIONS: EmployeeFbpAllocationDTO[] = [];
export const EMPTY_EMPLOYEES: EmployeeOptionDTO[] = [];

export const planRowKey = (p: FbpPlanDTO) => p.id;
export const allocationRowKey = (a: EmployeeFbpAllocationDTO) => a.id;

export const FBP_PLANS_QUERY_KEY = ["payroll", "fbp-plans"] as const;
export const FBP_ALLOCATIONS_QUERY_KEY = ["payroll", "fbp-allocations"] as const;

/** Backend lists return bare arrays (unwrapped); tolerate {rows} too. */
export function normalizeFbpList<T>(payload: unknown): T[] {
  if (Array.isArray(payload)) return payload as T[];
  if (payload && typeof payload === "object") {
    const rows = (payload as { rows?: unknown }).rows;
    if (Array.isArray(rows)) return rows as T[];
  }
  return [];
}

export async function loadFbpPlans(): Promise<FbpPlanDTO[]> {
  return normalizeFbpList<FbpPlanDTO>(await api.get<unknown>("/api/v1/tenant/payroll/fbp-plans"));
}

export async function loadSalaryComponents(): Promise<SalaryComponentDTO[]> {
  return normalizeFbpList<SalaryComponentDTO>(
    await api.get<unknown>("/api/v1/tenant/payroll/salary-components"),
  );
}

/** Backend: null isActive on create means active; only explicit false is off. */
export function isFbpPlanActive(p: FbpPlanDTO): boolean {
  return p.isActive !== false;
}

export function salaryComponentLabel(c: SalaryComponentDTO): string {
  return `${c.name} (${c.key})`;
}

/**
 * Client mirror of the backend `FbpCalculator.validateAllocation` rules:
 * non-negative, within the head limit (when capped), and — for
 * restrict-override heads — exactly 0 or the full limit. Returns the
 * warning to show inline, or null when the amount is acceptable. The
 * server stays authoritative and its 400s surface verbatim via toast.
 */
export function fbpAmountWarning(
  head: { monthlyLimit: number | null; restrictOverride: boolean | null },
  amount: number,
  headLabel: string,
): string | null {
  if (!Number.isFinite(amount) || amount < 0) {
    return `${headLabel} amount cannot be negative.`;
  }
  if (head.restrictOverride === true) {
    const limit = head.monthlyLimit ?? 0;
    if (amount !== 0 && amount !== limit) {
      return `${headLabel} allows only 0 or the full limit ${inr(limit)} — this amount will be rejected.`;
    }
    return null;
  }
  if (head.monthlyLimit != null && amount > head.monthlyLimit) {
    return `Exceeds the monthly limit ${inr(head.monthlyLimit)} for ${headLabel} — the server will reject this.`;
  }
  return null;
}

export interface HeadForm {
  componentId: string;
  monthlyLimit: string; // "" = uncapped
  restrictOverride: boolean;
}

export const blankHead = (): HeadForm => ({ componentId: "", monthlyLimit: "", restrictOverride: false });

export function toHeadInputs(heads: HeadForm[]): FbpPlanComponentInput[] {
  return heads
    .filter((h) => h.componentId)
    .map((h, i) => ({
      componentId: h.componentId,
      monthlyLimit: h.monthlyLimit.trim() === "" ? null : Number(h.monthlyLimit),
      restrictOverride: Number(h.monthlyLimit) > 0 ? h.restrictOverride : false,
      sortOrder: i + 1,
    }));
}

export interface PlanForm {
  name: string;
  description: string;
  heads: HeadForm[];
}

export interface AllocationForm {
  employeeId: string;
  componentId: string;
  amount: string;
  financialYear: string;
}
