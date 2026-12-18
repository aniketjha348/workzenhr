// Payroll module DTOs (split from `@/lib/types` per plan §6 — the `Payroll`
// section moves here verbatim; `@/lib/types` is not edited in this wave and
// its copies are deleted when the types split lands in W23).
// `StatutoryProfileDTO` also lives here (plan §4/§6, W13): it is a payroll
// DTO mis-homed in `settings-statutory.tsx` — the settings wave repoints its
// copy in W21.
import type { ChapterVIACaps } from "./calculators/chapter-vi-a";

export interface PayrollRuleConfig {
  pf: { enabled: boolean; employeeRate: number; employerRate: number; wageCeilingMonthly: number };
  esi: { enabled: boolean; employeeRate: number; employerRate: number; grossThresholdMonthly: number };
  professionalTax: {
    enabled: boolean;
    slabs: { upToGrossMonthly: number; amount: number }[];
    /** Optional February amount (e.g. Maharashtra deducts ₹300 in February
     *  instead of the slab amount). Unset = the slab amount applies. */
    februaryAmount?: number;
    /** Optional annual PT ceiling (e.g. Maharashtra caps PT at ₹2,500/year).
     *  Unset = no cap. The engine trues up against YTD PT withheld. */
    annualCap?: number;
  };
  tds: {
    enabled: boolean;
    standardDeductionAnnual: number;
    slabs: { upToAnnualIncome: number; rate: number }[];
    cessRate: number;
    /** 87A rebate — NEW regime: nil tax up to this total income (₹12,00,000). */
    rebateLimitAnnual?: number;
    /** Maximum 87A rebate (NEW regime, ₹60,000). */
    rebateMaxAmount?: number;
    /** Marginal relief just above the rebate limit (NEW-regime proviso only). */
    rebateMarginalRelief?: boolean;
    /** OLD-regime 87A limit / maximum (₹5,00,000 / ₹12,500). */
    oldRebateLimitAnnual?: number;
    oldRebateMaxAmount?: number;
    /** OLD-regime schedule (slabs + standard deduction differ from NEW).
     *  Optional for back-compat; normalizeRuleConfig fills the statutory
     *  defaults when a stored config predates this field. */
    oldStandardDeductionAnnual?: number;
    oldSlabs?: { upToAnnualIncome: number; rate: number }[];
    /** Surcharge bands on total income (10% >₹50L, 15% >₹1Cr, 25% >₹2Cr). */
    surchargeSlabs?: { upToAnnualIncome: number; rate: number }[];
    /** OLD-regime bands; adds the 37% band above ₹5Cr. */
    oldSurchargeSlabs?: { upToAnnualIncome: number; rate: number }[];
    /** Cap tax+surcharge at the tax on the band threshold plus the excess.
     *  Defaults to true. */
    marginalRelief?: boolean;
    /** OLD-regime basic exemption for senior citizens 60+ (₹3,00,000) and
     *  very seniors 80+ (₹5,00,000); the general nil band is in oldSlabs[0]. */
    seniorBasicExemptionAnnual?: number;
    verySeniorBasicExemptionAnnual?: number;
    /** Chapter VI-A caps (versioned with the rule; defaults to the shipped
     *  statutory preset in calculators/chapter-vi-a.ts). */
    chapterVIACaps?: ChapterVIACaps;
  };
  gratuity: { enabled: boolean; provisionRate: number }; // employer provision on monthly basic
  /** Wages-50% rule (Code on Wages): the PF wage base is at least 50% of
   *  gross. Percent is FIXED at 50 in v1 (no config knob) — the toggle only
   *  switches the floor on/off. Optional for back-compat; absent = disabled
   *  (normalizeRuleConfig fills { enabled: false }). */
  wages50?: { enabled: boolean };
  /** Labour Welfare Fund (LWF): FLAT monthly employee/employer amounts
   *  (no proration, no wage ceiling in v1 — several state schedules are
   *  half-yearly/annual or wage-capped, which this shape cannot express).
   *  NO statutory amounts ship with the product: presets are intentionally
   *  empty (NEEDS-CA-VERIFICATION, see calculators/statutory-presets.ts);
   *  a tenant enables LWF only with amounts its CA advises for its state.
   *  Optional for back-compat; absent = disabled (normalizeRuleConfig
   *  fills { enabled: false, employeeMonthly: 0, employerMonthly: 0 }). */
  lwf?: { enabled: boolean; employeeMonthly?: number; employerMonthly?: number };
  statutoryBonus: {
    enabled: boolean;
    eligibilityWageMonthly: number; // Payment of Bonus Act eligibility ceiling
    calculationWageCapMonthly: number; // per-month wage cap for the bonus base
    minRate: number; // 8.33% by default
    maxRate: number; // 20% by default
  };
}

/**
 * One evaluated salary-component line for a computePayslip call (Task 6b).
 * `amount` is the FULL-MONTH evaluated amount (the engine prorates it by
 * paidDays/workingDays exactly like the legacy salary buckets). `category`
 * is the SalaryComponentCategory domain (EARNING | DEDUCTION |
 * EMPLOYER_CONTRIBUTION | BENEFIT | REIMBURSEMENT | INFO); only EARNING
 * lines feed gross. The inclusion flags define the statutory wage bases
 * (pfBase = Σ inPfWage, esiBase = Σ inEsiWage, bonusBase = Σ inBonusWage).
 * `isTaxable` is carried for template fidelity; v1 TDS annualisation stays
 * on (taxable-agnostic) gross with the HRA exemption engine-side — see
 * payroll-engine.ts.
 */
export interface PayrollComponentLine {
  key: string;
  category: string;
  amount: number;
  isTaxable: boolean;
  inPfWage: boolean;
  inEsiWage: boolean;
  inBonusWage: boolean;
}

export interface PayrollRuleDTO {
  id: string;
  version: number;
  name: string;
  config: PayrollRuleConfig;
  effectiveFrom: string;
  isActive: boolean;
  createdAt: string;
}

export interface SalaryStructureDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  basicMonthly: number;
  hraMonthly: number;
  otherAllowancesMonthly: number;
  variablePayMonthly: number;
  effectiveFrom: string;
  note: string | null;
  createdAt: string;
  /** Wave AC: per-employee salary template link (null = tenant default). */
  templateId?: string | null;
  /** Wave AC: explicit monthly CTC basis (null = legacy-gross fallback). */
  ctcMonthly?: number | null;
  /** Wave AD: per-employee divisor override (null = run divisor). */
  divisorWorkingDays?: number | null;
}

/** Slice F10/R1: run kind. All four are accepted by the backend create
 *  DTO (`PayrollRunCreateRequest.runType`, validated in `PayrollMapper`). */
export type PayrollRunType = "REGULAR" | "OFF_CYCLE" | "BONUS" | "FINAL_SETTLEMENT";

export const PAYROLL_RUN_TYPE_LABELS: Record<string, string> = {
  REGULAR: "Regular",
  OFF_CYCLE: "Off-cycle",
  BONUS: "Bonus",
  FINAL_SETTLEMENT: "Final settlement",
};

/** Slice F19 (backend V6/T2): one employee's HR-supplied bulk settlement
 *  amounts, mirroring `PayrollRunCreateRequest.ManualSettlementLine`.
 *  Every amount is optional — null/absent = not supplied (the lifecycle
 *  fact value stands); supplied amounts must be >= 0. Sent ONLY on
 *  FINAL_SETTLEMENT runs (`manualSettlementLines` on the create request). */
export interface ManualSettlementLineDTO {
  employeeId: string;
  noticePay?: number | null;
  gratuity?: number | null;
  reimbursement?: number | null;
  advances?: number | null;
  otherCredits?: number | null;
  recoveries?: number | null;
  statutoryDeductions?: number | null;
}

/** One row error from the settlement-lines CSV import transform
 *  (backend V6 `SettlementManualLinesImportController`): `row` is the
 *  CSV row number, `field` the offending column when applicable. */
export interface SettlementManualLineImportErrorDTO {
  row: number;
  field?: string | null;
  message: string;
}

/** Mirrors the V6 import-transform response: the valid transformed lines
 *  (attach verbatim as `manualSettlementLines` on create), the per-row
 *  errors for skipped rows (partial success), and the imported count. */
export interface SettlementManualLinesImportResultDTO {
  lines: ManualSettlementLineDTO[];
  errors: SettlementManualLineImportErrorDTO[];
  imported: number;
}

/** Stored criterion types (V19 CHECK mirror in
 *  `PayGroupMembershipResolver`). All four are creatable since Wave S4:
 *  EMPLOYEE_TYPE resolves via the payroll profile's employmentType field
 *  (`requireCreatableType` accepts LOCATION / DEPARTMENT / EMPLOYEE_TYPE /
 *  REPORTING_TAG). */
export type PayGroupCriteriaType = "LOCATION" | "DEPARTMENT" | "EMPLOYEE_TYPE" | "REPORTING_TAG";

/** Mirrors backend `PayrollPayGroupResponse`. */
export interface PayGroupDTO {
  id: string;
  name: string;
  criteriaType: PayGroupCriteriaType | string;
  criteriaValue: string;
  isActive: boolean | null;
  createdAt: string | null;
  updatedAt: string | null;
}

/** One validation-report issue (backend `ValidationIssue` nested record). */
export interface PayrollValidationIssueDTO {
  employeeId: string | null;
  payslipId?: string | null;
  code: string | null;
  severity: string | null;
  message: string | null;
}

/** Mirrors backend `PayrollRunValidationReportResponse`. Every issue is
 *  an ERROR today; `warnings` is a reserved, currently-empty grouping.
 *  The counter lists are informational summaries of the same payslips. */
export interface PayrollValidationReportDTO {
  runId: string | null;
  periodMonth?: number | null;
  periodYear?: number | null;
  runType?: string | null;
  payGroupId?: string | null;
  status?: string | null;
  totalPayslips?: number | null;
  errorCount?: number | null;
  warningCount?: number | null;
  errors: PayrollValidationIssueDTO[] | null;
  warnings: PayrollValidationIssueDTO[] | null;
  /** Payslips without a PAID payment stamp at report time. */
  unpaidPayslipCount?: number | null;
  /** Employees whose payslip net is negative (consent required before approval). */
  negativeNetEmployeeIds?: string[] | null;
  /** Employees whose payslip gross is zero. */
  zeroGrossEmployeeIds?: string[] | null;
}

/** One money metric in the variance report; previous/delta are null when the
 *  run has no earlier comparable run. */
export interface PayrollVarianceMetricDTO {
  current: number | null;
  previous: number | null;
  delta: number | null;
}

/** Per-employee movement between the current and previous run. `change` is
 *  NEW | LEFT | CHANGED | UNCHANGED. */
export interface PayrollEmployeeVarianceDTO {
  employeeId: string;
  change: string | null;
  currentGross: number | null;
  previousGross: number | null;
  grossDelta: number | null;
  currentNet: number | null;
  previousNet: number | null;
  netDelta: number | null;
}

/** Mirrors backend `PayrollRunVarianceResponse` (current vs previous run). */
export interface PayrollRunVarianceDTO {
  runId: string | null;
  periodMonth?: number | null;
  periodYear?: number | null;
  runType?: string | null;
  payGroupId?: string | null;
  previousRunId: string | null;
  previousPeriodMonth?: number | null;
  previousPeriodYear?: number | null;
  headcount: { current: number | null; previous: number | null; delta: number | null };
  gross: PayrollVarianceMetricDTO;
  deductions: PayrollVarianceMetricDTO;
  net: PayrollVarianceMetricDTO;
  tds: PayrollVarianceMetricDTO;
  employerCost: PayrollVarianceMetricDTO;
  employees: PayrollEmployeeVarianceDTO[] | null;
}

export interface PayrollRunDTO {
  id: string;
  periodMonth: number;
  periodYear: number;
  status: string;
  /** Slice R1: run kind (never null on the wire; legacy rows read back
   *  REGULAR) + nullable pay-group scope (null = whole tenant). The DTO
   *  carries no group name — the UI resolves it from the pay-groups list
   *  by id. Optional here so cached pre-R1 payloads stay valid and the
   *  runs list can hide the columns when no row carries them. */
  payGroupId?: string | null;
  runType?: PayrollRunType | string | null;
  workingDays: number;
  employeeCount: number;
  totalGross: number;
  totalDeductions: number;
  totalTds?: number;
  totalNet: number;
  employerCost: number;
  processedBy: string | null;
  approvedBy: string | null;
  paidAt: string | null;
  /** Wave AC lifecycle audit (PAID -> LOCKED / REVERSED). */
  lockedAt?: string | null;
  reversedAt?: string | null;
  reversalReason?: string | null;
  createdAt: string;
}

export interface TaxCertificateDTO {
  id: string;
  employeeId: string;
  employeeName: string | null;
  employeeCode: string | null;
  financialYear: string;
  formNumber: string;
  /** Task 13: BE-derived from the FY (≥2026 → "Form 130", else "Form 16");
   *  null only when the FY is malformed and no form number is stored. */
  formLabel: string | null;
  status: string;
  authenticationMethod: string | null;
  signatoryName: string | null;
  controlNumber: string | null;
  isDuplicate: boolean;
  annexureIByThisEmployer: boolean;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  tracesDownloadedAt: string | null;
  authenticatedAt: string | null;
  publishedAt: string | null;
  supersedesId: string | null;
  createdByEmail: string | null;
  createdAt: string;
}

export interface PayslipDTO {
  id: string;
  payrollRunId: string;
  runStatus?: string;
  periodMonth?: number;
  periodYear?: number;
  employeeId: string;
  /** Task 13: BE now stamps these (batch profile lookup; name falls back to
   *  the employee id server-side, code may be null when no profile row). */
  employeeName: string | null;
  employeeCode: string | null;
  workingDays: number;
  paidDays: number;
  lopDays: number;
  basic: number;
  hra: number;
  allowances: number;
  variablePay: number;
  gross: number;
  pfEmployee: number;
  pfWages?: number;
  epsWages?: number;
  employerPf?: number;
  esiEmployee: number;
  esiWages?: number;
  employerEsi?: number;
  edli?: number;
  tds: number;
  professionalTax: number;
  /** LWF employee share (config-driven flat monthly; absent/0 unless the
   *  tenant's rule enables LWF — no statutory preset ships). Optional so
   *  pre-LWF payslip DTO producers stay valid; run-detail mapping sets it. */
  lwf?: number;
  lwfEmployer?: number;
  otherDeductions: number;
  totalDeductions: number;
  net: number;
  gratuityProvision?: number;
  statutoryBonus?: number;
  ruleVersion: number;
  /** Wave AC: template used at compute time (null/absent in legacy mode). */
  templateId?: string | null;
  /** Wave AC: immutable snapshot JSON of the evaluated component lines. */
  calculationSnapshot?: string | null;
  /** Wave BK follow-up: batch presence flag from the payslip list read
   *  (arrears lines exist for this payslip's run+employee). Optional so
   *  producers that do not batch-load arrears (run detail/export) stay valid. */
  hasArrears?: boolean;
  /** Bank-payment tracking (record-payment endpoint): PAID | FAILED | null. */
  paymentStatus?: string | null;
  /** Local date (YYYY-MM-DD) the bank payment was recorded for. */
  paymentDate?: string | null;
  /** Bank reference / UTR recorded with the payment run. */
  paymentReference?: string | null;
  /** Why the bank rejected this employee's transfer (FAILED rows only). */
  paymentFailureReason?: string | null;
  /** Why this employee's payment is deliberately held (HELD rows only). */
  paymentHoldReason?: string | null;
}

/**
 * One persisted arrears line folded into a payslip (Wave F5), mirroring
 * backend `PayslipArrearsLineResponse`. Component rows carry one past-period
 * component's finalized -> revised -> delta; the `__STATUTORY__` row carries
 * the statutory delta map as raw JSON in `statutoryDeltasJson` (deltaGross,
 * deltaPfEmployee, deltaEsiEmployee, deltaProfessionalTax, deltaTds,
 * deltaNet, ...) and is not additive with the component rows.
 */
export interface PayslipArrearsLineDTO {
  id: string;
  payoutRunId?: string | null;
  sourcePayslipId?: string | null;
  revisedStructureId?: string | null;
  periodYear: number | null;
  periodMonth: number | null;
  kind: string | null;
  componentKey: string;
  category: string | null;
  finalizedAmount: number | null;
  revisedAmount: number | null;
  deltaAmount: number | null;
  statutoryDeltasJson?: string | null;
}

export interface PayslipArrearsDTO {
  payslipId: string;
  payrollRunId: string | null;
  employeeId: string;
  hasArrears: boolean;
  lines: PayslipArrearsLineDTO[];
}

export interface StatutoryProfileDTO {
  legalName: string | null;
  pan: string | null;
  tan: string | null;
  addressLine: string | null;
  city: string | null;
  state: string | null;
  pincode: string | null;
  phone: string | null;
  email: string | null;
  deductorCategory: string | null;
  responsiblePersonName: string | null;
  responsiblePersonDesignation: string | null;
  responsiblePersonPhone: string | null;
  pfEstablishmentCode: string | null;
  esiEmployerCode: string | null;
  ptRegistrationNumber: string | null;
}

// ---------- Loans & advances ----------

export interface LoanInstallmentDTO {
  id: string;
  periodMonth: number;
  periodYear: number;
  principalPortion: number;
  interestPortion: number;
  amount: number;
  status: string;
  payrollRunId: string | null;
  recoveredAt: string | null;
}

export interface EmployeeLoanDTO {
  id: string;
  employeeId: string;
  /** Task 13: BE stamps these (batch profile lookup); null when no profile row exists. */
  employeeName: string | null;
  employeeCode: string | null;
  kind: string;
  principal: number;
  interestRate: number;
  emiAmount: number;
  tenureMonths: number;
  startDate: string;
  outstandingPrincipal: number;
  status: string;
  reason: string | null;
  createdByEmail: string | null;
  approvedByEmail: string | null;
  approvedAt: string | null;
  closedAt: string | null;
  createdAt: string;
  recoveredAmount?: number;
  installmentCount?: number;
  pendingCount?: number;
}

export interface EmployeeLoanDetailDTO extends EmployeeLoanDTO {
  installments: LoanInstallmentDTO[];
}

/** Wire shape of `GET /loans/{id}` (backend `EmployeeLoanDetailResponse`):
 *  the loan is nested under `loan`, NOT flattened. The BE wrapper is NOT
 *  flattened (Task 13) — `LoansTab` unwraps `{loan, installments}` at its
 *  fetch boundary into the flat {@link EmployeeLoanDetailDTO} above. */
export interface EmployeeLoanDetailWireDTO {
  loan: EmployeeLoanDTO;
  installments: LoanInstallmentDTO[];
}

// ---------- Flexible benefit plans (FBP, backend V20) ----------

/** Mirrors backend `SalaryComponentResponse` (catalogue row used by the
 *  FBP plan-head component picker). */
export interface SalaryComponentDTO {
  id: string;
  key: string;
  name: string;
  category: string | null;
  isTaxable: boolean | null;
  inPfWage?: boolean | null;
  inEsiWage?: boolean | null;
  inBonusWage?: boolean | null;
  defaultKind?: string | null;
  sortOrder?: number | null;
  glExpenseAccount?: string | null;
  glLiabilityAccount?: string | null;
  createdAt?: string | null;
  updatedAt?: string | null;
}

/** One plan head, mirroring backend `FbpPlanComponentResponse`.
 *  `monthlyLimit` null = uncapped head; `componentKey`/`category` are
 *  enriched from the live salary component (null if it was deleted). */
export interface FbpPlanComponentDTO {
  id: string;
  planId: string;
  componentId: string;
  componentKey: string | null;
  category: string | null;
  isTaxable: boolean | null;
  monthlyLimit: number | null;
  restrictOverride: boolean | null;
  sortOrder: number | null;
}

/** Mirrors backend `FbpPlanResponse`. */
export interface FbpPlanDTO {
  id: string;
  name: string;
  description: string | null;
  isActive: boolean | null;
  components: FbpPlanComponentDTO[];
  createdAt: string | null;
  updatedAt: string | null;
}

/** One head of the session-scoped FBP catalog (slice U1, landed backend
 *  `FbpCatalogResponse.Head`): category (proof requirement), monthly
 *  limit and restrict flag included. `label` is the live salary
 *  component's display name (falls back to its key server-side);
 *  `monthlyLimit` null = uncapped head. Heads whose salary component was
 *  deleted never appear (dropped server-side). */
export interface FbpCatalogHeadDTO {
  componentId: string;
  componentKey: string | null;
  label: string | null;
  category: string | null;
  monthlyLimit: number | null;
  restrictOverride: boolean | null;
}

/** One plan of the session-scoped FBP catalog (slice U1, landed backend
 *  `FbpCatalogResponse`): `GET /fbp-allocations/me/catalog` returns a bare
 *  array of these. Only ACTIVE plans with at least one live head appear
 *  (no `isActive` on the wire), heads in plan sort order. The tolerant
 *  normalizer in `employees/ui/ess/useFbpCatalog.ts` maps this canonical
 *  shape (plus alias/envelope variants as a safety net) onto it. */
export interface FbpCatalogPlanDTO {
  planId: string;
  planName: string;
  heads: FbpCatalogHeadDTO[];
}

/** Write shape for one plan head (`FbpPlanComponentRequest`). */
export interface FbpPlanComponentInput {
  componentId: string;
  monthlyLimit?: number | null;
  restrictOverride?: boolean;
  sortOrder?: number;
}

// ---------- Salary templates (backend `SalaryTemplateController`) ----------

/** One template line, mirroring backend `TemplateComponentResponse`.
 *  `kind` is one of FIXED | PERCENT_OF_BASIC | PERCENT_OF_GROSS |
 *  PERCENT_OF_CTC | BALANCE_OF_CTC | FORMULA (SalaryComponents); `value`
 *  is the fixed amount or the percentage per kind (unused for
 *  BALANCE_OF_CTC); `formula` is the safe-DSL expression (FORMULA only). */
export interface TemplateComponentDTO {
  id: string;
  templateId: string;
  componentId: string;
  kind: string | null;
  value: number | null;
  formula: string | null;
  sortOrder: number | null;
}

/** Mirrors backend `SalaryTemplateResponse`. At most one template per
 *  tenant is `isDefault` — it applies to employees whose structure has
 *  no template of its own. */
export interface SalaryTemplateDTO {
  id: string;
  name: string;
  description: string | null;
  isDefault: boolean | null;
  effectiveFrom: string | null;
  components: TemplateComponentDTO[];
  createdAt: string | null;
  updatedAt: string | null;
}

/** Write shape for one template line (`TemplateComponentLineRequest`). */
export interface TemplateComponentInput {
  componentId: string;
  kind?: string | null;
  value?: number | null;
  formula?: string | null;
  sortOrder?: number | null;
}

/** Mirrors backend `EmployeeFbpAllocationResponse`: one employee's
 *  full-month choice for one plan head in one financial year.
 *  The proof fields are additive/optional (slice F11/T1): absent on the
 *  pre-T1 wire shape; when T1 lands them the ESS proof section keys off
 *  them (see `readAllocationProof` in `ui/FbpProofs.tsx`, which also
 *  tolerates alias field names). */
export interface EmployeeFbpAllocationDTO {
  id: string;
  employeeId: string;
  planId: string;
  componentId: string;
  monthlyAmount: number | null;
  financialYear: string;
  createdAt: string | null;
  updatedAt: string | null;
  /** T1 (optional): salary-component category of the head, when enriched. */
  category?: string | null;
  /** T1 (optional): whether this head needs an investment/expense proof. */
  requiresProof?: boolean | null;
  proofRequired?: boolean | null;
  /** T1 (optional): latest proof status for this allocation head. */
  proofStatus?: string | null;
  proofClaimedAmount?: number | null;
  proofApprovedAmount?: number | null;
  proofReviewNote?: string | null;
}

/** FBP proof lifecycle (T1): employee-submitted claims on reimbursement
 *  heads move PENDING -> APPROVED / REJECTED (REJECTED may be resubmitted).
 *  Kept open-ended (`string`) so unknown backend values render verbatim. */
export type FbpProofStatus = "PENDING" | "APPROVED" | "REJECTED" | (string & {});

/** One employee FBP proof, mirroring backend `FbpProofResponse` (T1,
 *  `FbpProofController`): amounts are full-month; `allocatedMonthly` is
 *  the employee's allocation for the same plan/component/FY (review cap
 *  hint). `normalizeFbpProof` in `ui/FbpProofs.tsx` maps wire shapes
 *  onto this canonical form. */
export interface FbpProofDTO {
  id: string;
  employeeId: string | null;
  employeeName?: string | null;
  employeeCode?: string | null;
  allocationId?: string | null;
  planId?: string | null;
  componentId?: string | null;
  componentKey?: string | null;
  componentLabel?: string | null;
  category?: string | null;
  financialYear: string | null;
  /** Employee-claimed amount (full-month claim against the head). */
  claimedAmount: number | null;
  /** HR-approved amount (set on APPROVED; defaults to claimed at review). */
  approvedAmount?: number | null;
  /** Full-month allocated amount for the head, when the DTO carries it
   *  (used only as a client-side cap hint at review time). */
  allocatedMonthly?: number | null;
  status: FbpProofStatus;
  reviewNote?: string | null;
  submittedAt?: string | null;
  reviewedAt?: string | null;
  createdAt?: string | null;
  updatedAt?: string | null;
}

/** Normalized FBP metadata parsed from a payslip `calculationSnapshot`
 *  (slice F11; T1 adds per-line fbp fields + a summary object). All
 *  amounts are full-month unless named `prorated*` (this period, after
 *  paid-days proration — the amounts actually paid inside gross). */
export interface PayslipFbpLineSnapshot {
  key: string;
  label: string;
  category: string | null;
  exempt: boolean | null;
  allocatedMonthly: number | null;
  effectiveMonthly: number | null;
  proratedMonthly: number | null;
  /** Proof-adjusted prorated exempt amount this period (T1; null pre-T1). */
  proratedExemptMonthly: number | null;
}

export interface PayslipFbpSnapshot {
  lines: PayslipFbpLineSnapshot[];
  totalAllocatedMonthly: number | null;
  totalEffectiveMonthly: number | null;
  totalProratedMonthly: number | null;
  /** Proof-adjusted exempt totals (T1 summary; fall back to line sums). */
  totalExemptMonthly: number | null;
  totalProratedExemptMonthly: number | null;
  /** totalProratedExemptMonthly × 12 — the exact TDS exemption input (T1). */
  totalExemptAnnualized: number | null;
  basketMonthly: number | null;
  residualMonthly: number | null;
  proratedResidualMonthly: number | null;
}

// ---------- GL journal (slice R3, V21) ----------

/** Mirrors backend `PayrollJournalLineResponse` (amounts are BigDecimal → number). */
export interface PayrollJournalLineDTO {
  id: string;
  journalId: string;
  accountCode: string;
  accountName: string;
  debit: number;
  credit: number;
  componentKey: string;
  employeeId: string | null;
  sortOrder: number | null;
}

/** GL posting timing (slice F12): CASH = journal dated at payment
 *  (`paidAt`, the backend default), ACCRUAL = dated at period end. */
export type PayrollJournalTiming = "CASH" | "ACCRUAL";

/** Mirrors backend `PayrollJournalReversalResponse` (slice V2): the additive
 *  summary nested on the ORIGINAL journal's GET response when its accrual
 *  reversal exists. The reversal's own lines are not embedded (they mirror
 *  the original's; line-level view is in the CSV exports). */
export interface PayrollJournalReversalSummaryDTO {
  id: string;
  journalDate: string;
  narration: string | null;
  totalDebit: number;
  totalCredit: number;
}

/** Mirrors backend `PayrollJournalResponse`. `timing` is the posting basis
 *  (`CASH` | `ACCRUAL`, V29; pre-V29 journals read CASH) — optional here so
 *  cached older payloads stay valid, and the UI must not infer a basis from
 *  `journalDate`/`narration` when it is absent. U2 reversal fields
 *  (`reversesJournalId` / `isReversal`) are additive/optional so cached
 *  pre-U2 payloads stay valid. Verified wire shape: GET always returns
 *  the ORIGINAL journal (`reversesJournalId` null); a reversal journal is
 *  reachable only as the reverse-accrual POST response. The DTO carries
 *  no `isReversed` flag for the original — instead V2 nests a `reversal`
 *  summary on the original's GET response (`?includeReversal` defaults
 *  true) when it has been reversed; the UI must not invent other fields. */
export interface PayrollJournalDTO {
  id: string;
  payrollRunId: string;
  journalDate: string;
  narration: string;
  timing?: string | null;
  totalDebit: number;
  totalCredit: number;
  createdBy: string | null;
  status: string;
  createdAt: string;
  lines: PayrollJournalLineDTO[] | null;
  /** U2 (additive): id of the accrual original this journal reverses; null/absent = not a reversal. */
  reversesJournalId?: string | null;
  /** U2 (additive, derived server-side from `reversesJournalId`): true when this journal is itself a reversing entry. */
  isReversal?: boolean | null;
  /** V2 (additive): summary of this journal's accrual reversal on the
   *  original's GET response; null/absent = not reversed (or not asked). */
  reversal?: PayrollJournalReversalSummaryDTO | null;
}

/** Mirrors backend `PayrollGlConfigResponse` (slice T10): the tenant's
 *  effective GL config. GET returns the builder defaults
 *  (`SALARY_PAYABLE_NET` / "Salary payable (net)" / false) when no config row
 *  exists yet, so the form can prefill with what generation would use.
 *  `clearingAccountName` may be null (blank stored name → chart default). */
export interface PayrollGlConfigDTO {
  clearingAccountCode: string;
  clearingAccountName: string | null;
  accrualDefault: boolean;
}

// ---------- Contractors (slice R4, V22) ----------

/** TDS sections accepted by the backend (`ContractorTdsSection`); null on
 *  create means NONE. Rates: TECHNICAL_194J 2%, PROFESSIONAL_194J 10%. */
export type ContractorTdsSection = "NONE" | "TECHNICAL_194J" | "PROFESSIONAL_194J";

/** Payment methods accepted by the backend (`ContractorMapper.PAYMENT_METHODS`);
 *  null on create means BANK_TRANSFER. */
export type ContractorPaymentMethod = "BANK_TRANSFER" | "CASH" | "CHEQUE" | "MANUAL";

/** Mirrors backend `ContractorResponse`. Deliberately has NO full bank
 *  account number — only the derived `bankAccountLast4` (write-only account
 *  input on the form; display shows last-4). `tdsRateOverride` is a fraction
 *  (0.05 = 5%), null = the section rate. */
export interface ContractorDTO {
  id: string;
  tenantId: string;
  contractorCode: string;
  name: string;
  email: string | null;
  phone: string | null;
  pan: string | null;
  bankAccountLast4: string | null;
  bankIfsc: string | null;
  bankName: string | null;
  payRateMonthly: number | null;
  paymentMethod: string | null;
  tdsSection: string | null;
  tdsRateOverride: number | null;
  epfEnabled: boolean | null;
  esiEnabled: boolean | null;
  uan: string | null;
  esiNumber: string | null;
  departmentId: string | null;
  designationId: string | null;
  managerEmployeeId: string | null;
  contractStart: string | null;
  contractEnd: string | null;
  status: string;
  portalEmail: string | null;
  /** Portal-token expiry (V30 backend field; note this interface predates
   *  its addition to `ContractorResponse`, hence optional). Null = no token
   *  minted OR a legacy never-expiring token — the DTO exposes no separate
   *  has-token flag, so a null must not be read as "no token". */
  portalTokenExpiresAt?: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

/** Mirrors backend `ContractorPayslipResponse` (amounts frozen at generation). */
export interface ContractorPayslipDTO {
  id: string;
  contractorId: string;
  payrollRunId: string;
  periodYear: number | null;
  periodMonth: number | null;
  gross: number | null;
  tds: number | null;
  tdsRateApplied: number | null;
  pfEmployee: number | null;
  esiEmployee: number | null;
  totalDeductions: number | null;
  net: number | null;
  employerPf: number | null;
  employerEsi: number | null;
  edli: number | null;
  paymentStatus: string | null;
  paidDate: string | null;
  createdAt: string | null;
}

/** Mirrors backend `ContractorGenerationSummaryResponse`. Totals cover ONLY
 *  the payslips generated by that call; already-existing period payslips are
 *  counted in `skippedExistingCount` and excluded from totals. */
export interface ContractorGenerationSummaryDTO {
  payrollRunId: string;
  periodYear: number | null;
  periodMonth: number | null;
  eligibleCount: number;
  generatedCount: number;
  skippedExistingCount: number;
  totalGross: number;
  totalTds: number;
  totalDeductions: number;
  totalNet: number;
  totalEmployerCost: number;
}

/** Mirrors backend `ContractorPortalTokenResponse` (slice S2, expiry since
 *  V30): `portalToken` is the RAW token returned exactly once (only its
 *  SHA-256 hash is stored); re-minting/rotating burns the previous token and
 *  resets the expiry. Optional here so pre-V30 payloads stay valid. */
export interface ContractorPortalTokenDTO {
  contractorId: string;
  portalToken: string;
  portalTokenExpiresAt?: string | null;
}
