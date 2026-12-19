// WorkZen HR — Onboarding & Exit: V14 lifecycle DTOs (offers, preboarding,
// exit-flow configs) + shared constants for the F2 lifecycle UI slice.
// Shapes mirror the backend records in modules/lifecycle/application
// (OfferDto, PreboardingDto, FieldReviewDto, ExitFlowConfigDto).

import type { HrTaskDTO, HrTaskTemplateDTO } from "@/modules/lifecycle/types";
import { exitTypeLabel } from "./exit-constants";

export const OFFERS_URL = "/api/v1/tenant/lifecycle/offers";
export const PREBOARDING_URL = "/api/v1/tenant/lifecycle/preboarding";
export const EXIT_FLOWS_URL = "/api/v1/tenant/lifecycle/exit-flows";
export const LETTER_TEMPLATES_URL = "/api/v1/tenant/letters/templates";

// ---------- Offers ----------

export interface OfferDto {
  id: string;
  candidateRef: string | null;
  employeeId: string | null;
  candidateName: string | null;
  candidateEmail: string | null;
  jobTitle: string | null;
  templateId: string | null;
  templateSnapshot: string | null;
  issuedLetterRequestId: string | null;
  compSummary: string | null;
  compDetail: string | null;
  payScheduleType: string | null; // ANNUAL | MONTHLY | DAILY | HOURLY
  payScheduleAmount: number | null;
  currency: string | null;
  joiningDate: string | null;
  status: string; // DRAFT | SENT | ACCEPTED | DECLINED | WITHDRAWN | EXPIRED (lazy)
  esignStatus: string | null;
  /** Envelope id mirrored from the documents-owned e-sign flow (V64). */
  esignEnvelopeId?: string | null;
  /** Documents-register id of the returned signed PDF (V64). */
  esignSignedDocumentId?: string | null;
  expiresAt: string | null;
  respondedAt: string | null;
  respondedBy: string | null;
  responseNote: string | null;
  supersedesId: string | null;
  createdBy: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

export const PAY_SCHEDULE_OPTIONS = [
  { value: "ANNUAL", label: "Annual" },
  { value: "MONTHLY", label: "Monthly" },
  { value: "DAILY", label: "Daily" },
  { value: "HOURLY", label: "Hourly" },
];

export function payScheduleLabel(type: string | null | undefined): string {
  return PAY_SCHEDULE_OPTIONS.find((o) => o.value === type)?.label ?? type ?? "";
}

/** "INR 50,000 / month" style pay-schedule display (amount may be absent). */
export function formatOfferPay(offer: OfferDto): string {
  const per = { ANNUAL: "/ year", MONTHLY: "/ month", DAILY: "/ day", HOURLY: "/ hour" } as Record<string, string>;
  const suffix = per[offer.payScheduleType ?? ""] ?? "";
  if (offer.payScheduleAmount == null) return payScheduleLabel(offer.payScheduleType) || "—";
  const amount = new Intl.NumberFormat("en-IN", { maximumFractionDigits: 2 }).format(offer.payScheduleAmount);
  return `${offer.currency ?? "INR"} ${amount} ${suffix}`.trim();
}

/** Offers that can still be sent / withdrawn / responded to (backend gates). */
export function offerIsLive(offer: OfferDto): boolean {
  return offer.status === "DRAFT" || offer.status === "SENT";
}

// ---------- Preboarding ----------

export interface PreboardingDto {
  id: string;
  candidateRef: string | null;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  dateOfBirth: string | null;
  gender: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  country: string | null;
  pincode: string | null;
  emergencyContactName: string | null;
  emergencyContactPhone: string | null;
  departmentId: string | null;
  designationId: string | null;
  locationId: string | null;
  employmentType: string | null;
  joiningDate: string | null;
  salaryMonthly: number | null;
  bankName: string | null;
  /** Derived last-4 only — the full account number never leaves the API. */
  bankAccountLast4: string | null;
  ifscCode: string | null;
  /** Derived last-4 only — the full PAN never leaves the API. */
  panLast4: string | null;
  bgvStatus: string | null;
  status: string; // INVITED | SUBMITTED | VERIFIED | CONVERTED | EXPIRED (lazy)
  hrPartner: string | null;
  linkedEmployeeId: string | null;
  inviteExpiresAt: string | null;
  submittedAt: string | null;
  verifiedAt: string | null;
  verifiedBy: string | null;
  convertedAt: string | null;
  openReviewCount: number;
  createdAt: string | null;
  updatedAt: string | null;
}

export interface FieldReviewDto {
  id: string;
  preboardingId: string;
  fieldName: string;
  comment: string;
  status: string; // OPEN | RESOLVED
  candidateResponse: string | null;
  resolutionNote: string | null;
  raisedBy: string | null;
  raisedAt: string | null;
  resolvedBy: string | null;
  resolvedAt: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

/**
 * Flaggable preboarding fields — VERIFIED against the backend allowlist
 * `PreboardingServiceImpl.FLAGABLE_FIELDS` (27 fields). Note: `country`
 * is NOT flaggable (not in the backend set, and not submittable via the
 * submit DTO either); dept/designation/manager/location/joiningDate/
 * salaryMonthly/bgvStatus ARE flaggable even though a few are id fields.
 */
export const FLAGABLE_FIELDS: { value: string; label: string }[] = (
  [
    "firstName",
    "lastName",
    "email",
    "phone",
    "dateOfBirth",
    "gender",
    "address",
    "city",
    "state",
    "pincode",
    "emergencyContactName",
    "emergencyContactPhone",
    "departmentId",
    "designationId",
    "managerId",
    "locationId",
    "employmentType",
    "joiningDate",
    "salaryMonthly",
    "bankName",
    "bankAccountNumber",
    "ifscCode",
    "pan",
    "uan",
    "esiNumber",
    "pfNumber",
    "bgvStatus",
  ] as const
).map((value) => ({ value, label: prettifyField(value) }));

function prettifyField(field: string): string {
  const special: Record<string, string> = {
    ifscCode: "IFSC code",
    pan: "PAN",
    uan: "UAN",
    esiNumber: "ESI number",
    pfNumber: "PF number",
    bgvStatus: "BGV status",
    dateOfBirth: "Date of birth",
    salaryMonthly: "Monthly salary",
    departmentId: "Department",
    designationId: "Designation",
    managerId: "Manager",
    locationId: "Location",
    employmentType: "Employment type",
    joiningDate: "Joining date",
  };
  if (special[field]) return special[field];
  return field
    .replace(/([a-z])([A-Z])/g, "$1 $2")
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

export function flagableFieldLabel(fieldName: string): string {
  return FLAGABLE_FIELDS.find((f) => f.value === fieldName)?.label ?? prettifyField(fieldName);
}

export const EMPLOYMENT_TYPE_OPTIONS = [
  { value: "FULL_TIME", label: "Full-time" },
  { value: "PART_TIME", label: "Part-time" },
  { value: "CONTRACT", label: "Contract" },
  { value: "INTERN", label: "Intern" },
];

export const BGV_STATUS_OPTIONS = [
  { value: "NOT_STARTED", label: "Not started" },
  { value: "CONSENTED", label: "Consented" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "CLEAR", label: "Clear" },
  { value: "FLAG", label: "Flagged" },
];

/** "•••• 4231" masked display for API-returned last-4 values. */
export function maskLast4(last4: string | null | undefined): string {
  return last4 ? `•••• ${last4}` : "—";
}

// ---------- Exit-flow configs ----------

export interface ExitFlowConfigDto {
  id: string;
  exitType: string; // RESIGNATION | TERMINATION | DECEASED | RETIREMENT | CONTRACT_END
  name: string;
  /** JSON array string of clearance steps (stored verbatim server-side). */
  clearanceSteps: string;
  isActive: boolean;
  createdBy: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

/** Backend `ExitFlowConfigCreateRequestDto` exitType pattern (incl. DECEASED). */
export const EXIT_FLOW_TYPE_OPTIONS = ["RESIGNATION", "TERMINATION", "DECEASED", "RETIREMENT", "CONTRACT_END"].map(
  (value) => ({ value, label: exitTypeLabel(value) })
);

/** One clearance step as edited in the flow form; unknown keys are preserved. */
export interface ClearanceStepRow {
  title: string;
  category: string;
  offsetDays: string;
  mandatory: boolean;
  /** Original parsed object — extra keys (description, assigneeEmail, remindBeforeDays…) survive a save. */
  raw: Record<string, unknown>;
}

export function parseClearanceSteps(json: string): { steps: ClearanceStepRow[]; rawOk: boolean } {
  try {
    const parsed: unknown = JSON.parse(json);
    if (!Array.isArray(parsed)) return { steps: [], rawOk: false };
    const steps: ClearanceStepRow[] = parsed
      .filter((s): s is Record<string, unknown> => typeof s === "object" && s !== null)
      .filter((s) => typeof s.title === "string" && (s.title as string).trim() !== "")
      .map((s) => ({
        title: String(s.title),
        category: typeof s.category === "string" ? s.category : "HR",
        offsetDays: typeof s.offsetDays === "number" ? String(s.offsetDays) : "0",
        mandatory: s.mandatory !== false,
        raw: s,
      }));
    return { steps, rawOk: true };
  } catch {
    return { steps: [], rawOk: false };
  }
}

export function serializeClearanceSteps(steps: ClearanceStepRow[]): string {
  return JSON.stringify(
    steps
      .filter((s) => s.title.trim() !== "")
      .map((s) => ({
        ...s.raw,
        title: s.title.trim(),
        category: s.category,
        offsetDays: Number(s.offsetDays) || 0,
        mandatory: s.mandatory,
      }))
  );
}

// ---------- V14 task/template extensions ----------
// The shared lifecycle DTO types (modules/lifecycle/types) predate V14; the
// backend already returns mandatory/remindBeforeDays/versionNo/dependsOn.
// These intersections read them without editing the shared types file.

export type HrTaskV14 = HrTaskDTO & {
  dependsOnTaskId?: string | null;
  mandatory?: boolean | null;
  remindBeforeDays?: number | null;
  templateVersionNo?: number | null;
  completionOverrideReason?: string | null;
};

export type HrTaskTemplateV14 = HrTaskTemplateDTO & {
  versionNo?: number | null;
  departmentId?: string | null;
  designationId?: string | null;
  locationId?: string | null;
  employmentType?: string | null;
  mandatory?: boolean | null;
  remindBeforeDays?: number | null;
  dependsOnTemplateId?: string | null;
};
