// Leave-type form model: eligibility JSON parse/serialize, accrual/sandwich
// option lists and the TypeForm shape. Pure logic only — LeaveTypeDialog owns
// the UI. Verified against backend LeaveEligibilityPolicy + LeaveTypeServiceImpl.
import type { LeaveEligibilityPolicy, LeaveTypeRow } from "@/modules/leave/types";

// Accrual fields (Task 5a) ride on the API row; `LeaveTypeRow` in ../types
// does not declare them yet, so extend it locally here.
export type AccrualLeaveTypeRow = LeaveTypeRow & {
  accrualModel?: string | null;
  accrualAmount?: number | string | null;
  accrualCeiling?: number | string | null;
};

export const ACCRUAL_MODEL_OPTIONS = [
  { value: "UPFRONT", label: "Upfront (at cycle start)" },
  { value: "MONTHLY", label: "Monthly (prorated)" },
  { value: "ANNIVERSARY", label: "Anniversary (joining date)" },
] as const;

export const accrualModelOf = (t: AccrualLeaveTypeRow | null): string =>
  t?.accrualModel && ACCRUAL_MODEL_OPTIONS.some((o) => o.value === t.accrualModel)
    ? t.accrualModel
    : "UPFRONT";

// V16 sandwich policies (backend CreateLeaveTypeRequest pattern, enforced
// server-side; NONE is the pre-V16 byte-identical default).
export const SANDWICH_POLICY_OPTIONS = [
  { value: "NONE", label: "None (weekly offs & holidays excluded)" },
  { value: "INCLUDE_WEEKENDS", label: "Include weekends (weekly off days)" },
  { value: "INCLUDE_HOLIDAYS", label: "Include holidays" },
  { value: "INCLUDE_BOTH", label: "Include weekends and holidays" },
] as const;

export const sandwichPolicyOf = (t: AccrualLeaveTypeRow | null): string =>
  t?.sandwichPolicy && SANDWICH_POLICY_OPTIONS.some((o) => o.value === t.sandwichPolicy)
    ? t.sandwichPolicy
    : "NONE";

/** Form-side eligibility state (arrays + string numerics, dialog pattern). */
export interface EligibilityForm {
  departmentIds: string[];
  designationIds: string[];
  locationIds: string[];
  employmentTypes: string[];
  minTenureMonths: string;
  /** Checked = probationers eligible; unchecked blocks probationers (false). */
  probationEligible: boolean;
  effectiveFrom: string;
}

const EMPTY_ELIGIBILITY_FORM: EligibilityForm = {
  departmentIds: [],
  designationIds: [],
  locationIds: [],
  employmentTypes: [],
  minTenureMonths: "",
  probationEligible: true,
  effectiveFrom: "",
};

const asStringList = (v: unknown): string[] =>
  Array.isArray(v) ? v.filter((x): x is string => typeof x === "string" && x.trim().length > 0) : [];

/** Defensive parse of a stored eligibilityJson (backend stores canonical JSON or null). */
export function parseEligibilityJson(json: string | null | undefined): EligibilityForm {
  if (!json) return EMPTY_ELIGIBILITY_FORM;
  try {
    const p = JSON.parse(json) as LeaveEligibilityPolicy;
    return {
      departmentIds: asStringList(p.departmentIds),
      designationIds: asStringList(p.designationIds),
      locationIds: asStringList(p.locationIds),
      employmentTypes: asStringList(p.employmentTypes),
      minTenureMonths: p.minTenureMonths == null ? "" : String(p.minTenureMonths),
      // Only an explicit false restricts; true/absent both mean eligible.
      probationEligible: p.probationEligible !== false,
      effectiveFrom: typeof p.effectiveFrom === "string" ? p.effectiveFrom : "",
    };
  } catch {
    return EMPTY_ELIGIBILITY_FORM;
  }
}

/**
 * Serializes the eligibility builder to the backend `eligibilityJson` string.
 * Verified against backend LeaveEligibilityPolicy + LeaveTypeServiceImpl:
 * - only the seven known fields are emitted (unknown fields -> 400);
 * - blank/null/absent = unrestricted, and the stored canonical form is null
 *   when nothing restricts;
 * - on PATCH a BLANK string clears the restriction (an omitted/null field
 *   would leave it unchanged) — so an empty builder serializes to "" here,
 *   which is correct for both create (unrestricted) and patch (clear);
 * - `probationEligible: true` is functionally identical to absent (only
 *   false blocks), so it is omitted; `minTenureMonths` is omitted when blank.
 */
export function serializeEligibilityJson(e: EligibilityForm): string {
  const out: Record<string, unknown> = {};
  const list = (xs: string[]) => [...new Set(xs.map((x) => x.trim()).filter(Boolean))];
  const departmentIds = list(e.departmentIds);
  if (departmentIds.length) out.departmentIds = departmentIds;
  const designationIds = list(e.designationIds);
  if (designationIds.length) out.designationIds = designationIds;
  const locationIds = list(e.locationIds);
  if (locationIds.length) out.locationIds = locationIds;
  const employmentTypes = list(e.employmentTypes);
  if (employmentTypes.length) out.employmentTypes = employmentTypes;
  const tenure = e.minTenureMonths.trim();
  if (tenure !== "") {
    const n = Math.trunc(Number(tenure));
    if (Number.isFinite(n) && n >= 0) out.minTenureMonths = n;
  }
  if (e.probationEligible === false) out.probationEligible = false;
  if (e.effectiveFrom) out.effectiveFrom = e.effectiveFrom;
  return Object.keys(out).length ? JSON.stringify(out) : "";
}

export const isBlankOrIntInRange = (s: string, min: number, max: number): boolean => {
  const t = s.trim();
  if (t === "") return true;
  const n = Number(t);
  return Number.isInteger(n) && n >= min && n <= max;
};

export const isBlankOrNonNegative = (s: string): boolean =>
  s.trim() === "" || (Number.isFinite(Number(s)) && Number(s) >= 0);

export interface TypeForm {
  name: string;
  code: string;
  annualQuota: string;
  isPaid: boolean;
  requiresApproval: boolean;
  carryForward: boolean;
  accrualModel: string;
  accrualAmount: string;
  accrualCeiling: string;
  colorKey: string;
  // V16 policy layer (eligibility rides as its own builder state; the save
  // mutation serializes it via serializeEligibilityJson).
  eligibility: EligibilityForm;
  sandwichPolicy: string;
  sandwichMaxDays: string;
  encashmentEligible: boolean;
  encashmentMinBalanceDays: string;
  encashmentMaxDays: string;
  carryForwardExpiryMonths: string;
  allowNegativeBalance: boolean;
  // V64: requests longer than N days need a supporting document ("" = no rule).
  documentRequiredAfterDays: string;
}

export const EMPTY_TYPE_FORM: TypeForm = {
  name: "",
  code: "",
  annualQuota: "12",
  isPaid: true,
  requiresApproval: true,
  carryForward: false,
  accrualModel: "UPFRONT",
  accrualAmount: "0",
  accrualCeiling: "",
  colorKey: "emerald",
  eligibility: EMPTY_ELIGIBILITY_FORM,
  sandwichPolicy: "NONE",
  sandwichMaxDays: "",
  encashmentEligible: false,
  encashmentMinBalanceDays: "",
  encashmentMaxDays: "",
  carryForwardExpiryMonths: "",
  allowNegativeBalance: false,
  documentRequiredAfterDays: "",
};
