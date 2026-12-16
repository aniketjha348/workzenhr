// Tax profiles - shared types and constants. Split from EmployeeTaxProfiles.tsx
// (behavior-preserving): row/response types, declaration fields, stable fallbacks.

export interface TaxRow {
  employeeId: string;
  employeeCode: string;
  employeeName: string;
  pan: string | null;
  dateOfBirth: string | null;
  regime: "NEW" | "OLD";
  hasProfile: boolean;
  grossSalary: number;
  basic: number;
  hra: number;
  allowances: number;
  pfEmployee: number;
  professionalTax: number;
  tdsDeducted: number;
  rentPaidAnnual: number;
  metroCity: boolean;
  priorEmployerIncome: number;
  priorEmployerTds: number;
  otherIncome: number;
  housePropertyLoss: number;
  declarations: Record<string, number>;
  flags: string[];
  declarationStatus?: string;
  submittedAt?: string | null;
  submittedByEmail?: string | null;
  reviewedByEmail?: string | null;
  reviewedAt?: string | null;
  reviewNote?: string | null;
  proofCount?: number;
}

export interface ProofRow {
  id: string;
  employeeId: string;
  financialYear: string;
  section: string;
  label: string;
  amount: number;
  status: string;
  createdByEmail: string | null;
  reviewedByEmail: string | null;
  reviewNote: string | null;
}
export interface TaxProfilesResponse {
  financialYear: string;
  rows: TaxRow[];
  totals: { employees: number; withProfile: number; gross: number; tds: number; flagged: number };
}

export const DECLARATION_FIELDS = [
  { key: "80C", label: "80C (PF, ELSS, LIC…)" },
  { key: "80CCD2", label: "80CCD(2) employer NPS" },
  { key: "80CCD1B", label: "80CCD(1B) NPS" },
  { key: "80D", label: "80D medical" },
  { key: "HOME_LOAN_INTEREST", label: "Home loan interest" },
  { key: "80G", label: "80G donations" },
  { key: "80TTA", label: "80TTA savings interest" },
];

export const inr = (n: number) => `₹${Math.round(n).toLocaleString("en-IN")}`;

export const EMPTY_TAX_ROWS: TaxRow[] = [];
export const taxRowKey = (r: TaxRow) => r.employeeId;
