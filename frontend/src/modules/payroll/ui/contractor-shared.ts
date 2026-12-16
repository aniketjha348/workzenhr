// Shared types, option lists and pure helpers for the Contractors tab and its
// dialogs. Split out of ContractorsTab.tsx (no JSX in this module).
import type {
  ContractorDTO, ContractorPaymentMethod, ContractorPayslipDTO, ContractorTdsSection,
} from "@/modules/payroll/types";

// ---------- Options / labels (backend enums: ContractorMapper / ContractorTdsSection) ----------

export const CONTRACTOR_TDS_SECTION_LABELS: Record<string, string> = {
  NONE: "No TDS",
  TECHNICAL_194J: "Technical 194J · 2%",
  PROFESSIONAL_194J: "Professional 194J · 10%",
};

export const TDS_SECTION_OPTIONS: { value: ContractorTdsSection; label: string }[] = [
  { value: "NONE", label: "No TDS (NONE)" },
  { value: "TECHNICAL_194J", label: "Technical services — 194J (2%)" },
  { value: "PROFESSIONAL_194J", label: "Professional services — 194J (10%)" },
];

export const PAYMENT_METHOD_OPTIONS: { value: ContractorPaymentMethod; label: string }[] = [
  { value: "BANK_TRANSFER", label: "Bank transfer" },
  { value: "CASH", label: "Cash" },
  { value: "CHEQUE", label: "Cheque" },
  { value: "MANUAL", label: "Manual" },
];

export const CONTRACTOR_PAYMENT_METHOD_LABELS: Record<string, string> = {
  BANK_TRANSFER: "Bank transfer",
  CASH: "Cash",
  CHEQUE: "Cheque",
  MANUAL: "Manual",
};

/** Sentinel for the optional manager select (Radix forbids an empty value). */
export const NO_MANAGER = "__none__";

export const EMPTY_PAYSLIPS: ContractorPayslipDTO[] = [];
export const payslipRowKey = (p: ContractorPayslipDTO) => p.id;

export const CONTRACTORS_QUERY_KEY = ["payroll", "contractors"] as const;

// ---------- Form ----------

export interface ContractorForm {
  contractorCode: string;
  name: string;
  email: string;
  phone: string;
  pan: string;
  payRateMonthly: string;
  paymentMethod: ContractorPaymentMethod;
  tdsSection: ContractorTdsSection;
  /** Percent as typed (e.g. "5"); converted to a fraction (0.05) on submit. */
  tdsRateOverridePct: string;
  epfEnabled: boolean;
  esiEnabled: boolean;
  uan: string;
  esiNumber: string;
  bankName: string;
  /** Write-only: never seeded from the DTO (responses carry only last-4). */
  bankAccountNumber: string;
  bankIfsc: string;
  contractStart: string;
  contractEnd: string;
  /** "" = no manager (sentinel-handled at the select). */
  managerEmployeeId: string;
  portalEmail: string;
}

export const EMPTY_FORM: ContractorForm = {
  contractorCode: "", name: "", email: "", phone: "", pan: "",
  payRateMonthly: "", paymentMethod: "BANK_TRANSFER", tdsSection: "NONE",
  tdsRateOverridePct: "", epfEnabled: false, esiEnabled: false,
  uan: "", esiNumber: "", bankName: "", bankAccountNumber: "", bankIfsc: "",
  contractStart: "", contractEnd: "", managerEmployeeId: "", portalEmail: "",
};

export function formFromContractor(c: ContractorDTO): ContractorForm {
  return {
    contractorCode: c.contractorCode,
    name: c.name,
    email: c.email ?? "",
    phone: c.phone ?? "",
    pan: c.pan ?? "",
    payRateMonthly: c.payRateMonthly == null ? "" : String(c.payRateMonthly),
    paymentMethod: (PAYMENT_METHOD_OPTIONS.some((o) => o.value === c.paymentMethod)
      ? c.paymentMethod
      : "BANK_TRANSFER") as ContractorPaymentMethod,
    tdsSection: (TDS_SECTION_OPTIONS.some((o) => o.value === c.tdsSection)
      ? c.tdsSection
      : "NONE") as ContractorTdsSection,
    tdsRateOverridePct: c.tdsRateOverride == null ? "" : String(Number((Number(c.tdsRateOverride) * 100).toFixed(4))),
    epfEnabled: c.epfEnabled === true,
    esiEnabled: c.esiEnabled === true,
    uan: c.uan ?? "",
    esiNumber: c.esiNumber ?? "",
    bankName: c.bankName ?? "",
    bankAccountNumber: "",
    bankIfsc: c.bankIfsc ?? "",
    contractStart: c.contractStart ? c.contractStart.slice(0, 10) : "",
    contractEnd: c.contractEnd ? c.contractEnd.slice(0, 10) : "",
    managerEmployeeId: c.managerEmployeeId ?? "",
    portalEmail: c.portalEmail ?? "",
  };
}

export function validateForm(form: ContractorForm): boolean {
  if (!form.contractorCode.trim() || !form.name.trim()) return false;
  const rate = Number(form.payRateMonthly);
  if (form.payRateMonthly.trim() === "" || !Number.isFinite(rate) || rate < 0) return false;
  if (form.tdsRateOverridePct.trim() !== "") {
    const pct = Number(form.tdsRateOverridePct);
    if (!Number.isFinite(pct) || pct < 0 || pct > 100) return false;
  }
  if (form.contractStart && form.contractEnd && form.contractEnd < form.contractStart) return false;
  return true;
}

/** Builds the create/PATCH payload. Blank optional strings are omitted
 *  (undefined) — on PATCH the backend treats null/absent as "unchanged",
 *  and a blank bank account must never clear the stored number. The TDS
 *  override percent becomes the backend fraction (0.05 = 5%). */
export function buildPayload(form: ContractorForm) {
  const opt = (v: string) => (v.trim() ? v.trim() : undefined);
  return {
    contractorCode: form.contractorCode.trim(),
    name: form.name.trim(),
    email: opt(form.email),
    phone: opt(form.phone),
    pan: opt(form.pan),
    bankAccountNumber: opt(form.bankAccountNumber),
    bankIfsc: opt(form.bankIfsc),
    bankName: opt(form.bankName),
    payRateMonthly: Number(form.payRateMonthly),
    paymentMethod: form.paymentMethod,
    tdsSection: form.tdsSection,
    tdsRateOverride:
      form.tdsRateOverridePct.trim() === "" ? undefined : Number(form.tdsRateOverridePct) / 100,
    epfEnabled: form.epfEnabled,
    esiEnabled: form.esiEnabled,
    uan: opt(form.uan),
    esiNumber: opt(form.esiNumber),
    managerEmployeeId: opt(form.managerEmployeeId),
    contractStart: opt(form.contractStart),
    contractEnd: opt(form.contractEnd),
    portalEmail: opt(form.portalEmail),
  };
}

// ---------- Portal token helpers ----------

/** Portal-token presence as exposed on the DTO (F12): the backend
 *  `ContractorResponse` carries only `portalTokenExpiresAt` (null = no token
 *  minted OR a legacy never-expiring token), so a non-null expiry is the
 *  only positive has-token signal available. */
export function contractorHasPortalToken(c: ContractorDTO): boolean {
  return !!c.portalTokenExpiresAt;
}

export function contractorPortalTokenExpired(c: ContractorDTO): boolean {
  if (!c.portalTokenExpiresAt) return false;
  const t = new Date(c.portalTokenExpiresAt).getTime();
  return !Number.isNaN(t) && t < Date.now();
}

/** Relative hint ("expires in N days") for a future portal-token expiry
 *  (F15 polish). Null when there is no expiry, it is unparseable, or it has
 *  already passed (the expired badge covers that state). Whole days remaining,
 *  rounded up so a token expiring later today still reads "1 day". */
export function contractorPortalTokenExpiresInLabel(c: ContractorDTO): string | null {
  if (!c.portalTokenExpiresAt) return null;
  const t = new Date(c.portalTokenExpiresAt).getTime();
  if (Number.isNaN(t)) return null;
  const diffMs = t - Date.now();
  if (diffMs <= 0) return null;
  const days = Math.ceil(diffMs / 86_400_000);
  return days === 1 ? "expires in 1 day" : `expires in ${days} days`;
}

/** Expires-soon warning (F18 polish): the token is still valid but its expiry
 *  falls within 7 days. Null, unparseable or past expiries are not "soon" —
 *  the dash / expired badge already cover those states. */
export function contractorPortalTokenExpiresSoon(c: ContractorDTO): boolean {
  if (!c.portalTokenExpiresAt) return false;
  const t = new Date(c.portalTokenExpiresAt).getTime();
  if (Number.isNaN(t)) return false;
  const diffMs = t - Date.now();
  return diffMs > 0 && diffMs <= 7 * 86_400_000;
}

export function ratePctDisplay(fraction: number | null | undefined): string | null {
  if (fraction == null) return null;
  return `${Number((Number(fraction) * 100).toFixed(4))}%`;
}

// ---------- Payslip history normalization ----------

export type ContractorPayslipPayload =
  | ContractorPayslipDTO[]
  | { rows?: ContractorPayslipDTO[]; payslips?: ContractorPayslipDTO[] };

export function normalizeContractorPayslips(
  payload: ContractorPayslipPayload | null | undefined,
): ContractorPayslipDTO[] {
  if (!payload) return EMPTY_PAYSLIPS;
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload.rows)) return payload.rows;
  if (Array.isArray(payload.payslips)) return payload.payslips;
  return EMPTY_PAYSLIPS;
}
