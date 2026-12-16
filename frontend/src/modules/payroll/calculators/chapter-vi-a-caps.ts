// Chapter VI-A deductions with statutory caps and regime rules.
//
// Configuration-driven by design: the caps below are DATA (with their source
// note), and a tenant's versioned `PayrollRule.config.tds.chapterVIACaps`
// overrides them per rule version without touching this file. Calculation
// files never carry bare statutory numbers.
//
// Section mapping (Tax Year 2026-27):
//   Income-tax Act, 2025           Income-tax Act, 1961 (historical AYs)
//   §123 specified investments    80C / 80CCC / 80CCD(1) aggregate ₹1,50,000
//   §124(1)-(2) employer NPS      80CCD(2) — 10% of basic+DA (14% govt)
//   §124(3) additional NPS        80CCD(1B) ₹50,000
//   §126 health insurance         80D
// For tax years before 1 Apr 2026 the 1961 Act numbers apply; the limits
// encoded here are the same figures for the current cycle.
//
// The NEW regime permits ONLY the employer-NPS deduction (80CCD2); every
// other Chapter VI-A item is prohibited there. That is enforced here, not by
// the caller zeroing the total.
//
// Vendor model (like Zoho People/HRone): these are shipped defaults sourced
// from the Finance Act notifications for the tax year, fully overridable per
// tenant rule version. Employers verify against the official notifications
// for their assessment year — the software does not certify tax positions.

export type TaxRegime = "NEW" | "OLD";

export interface ChapterVIACaps {
  /** 80C + 80CCC + 80CCD(1) aggregate (Act 2025 §123). */
  section80CAggregate: number;
  /** Additional NPS 80CCD(1B) (Act 2025 §124(3)). */
  section80CCD1B: number;
  /** Employer NPS 80CCD(2) rate of basic+DA — non-government employer. */
  section80CCD2EmployerRate: number;
  /** Employer NPS 80CCD(2) rate of basic+DA — government employer. */
  section80CCD2EmployerRateGovt: number;
  /** 80D self/family, employee below 60 (Act 2025 §126). */
  section80D: number;
  /** 80D self/family, employee 60+. */
  section80DSenior: number;
  /** 80D parents, below 60. */
  section80DParents: number;
  /** 80D parents, 60+. */
  section80DParentsSenior: number;
  /** 80TTA savings interest (non-senior). */
  section80TTA: number;
  /** 80TTB interest (senior citizen) — mutually exclusive with 80TTA. */
  section80TTB: number;
  /** 80E education-loan interest: no statutory ceiling. */
  section80E: number;
  /** 80G qualifying-limit rate: donations in the "with limit" buckets count
   *  only up to this share of adjusted gross total income (statutorily 10%).
   *  The 100%/50% bucket split is encoded in declaration keys
   *  (80G_100_NOLIMIT, 80G_50_NOLIMIT, 80G_100_LIMIT, 80G_50_LIMIT; bare "80G"
   *  is the legacy 50%-with-limit bucket). */
  section80GQualifyingLimitRate: number;
  /** Pre-2025 name for 80G's sibling: §24(b) home-loan interest ceiling. */
  section24B: number;
}

export const CHAPTER_VIA_CAPS: ChapterVIACaps = {
  section80CAggregate: 150000,
  section80CCD1B: 50000,
  section80CCD2EmployerRate: 0.1,
  section80CCD2EmployerRateGovt: 0.14,
  section80D: 25000,
  section80DSenior: 50000,
  section80DParents: 25000,
  section80DParentsSenior: 50000,
  section80TTA: 10000,
  section80TTB: 50000,
  section80E: Number.POSITIVE_INFINITY,
  section80GQualifyingLimitRate: 0.1,
  section24B: 200000,
};

export const CHAPTER_VIA_CAPS_META = {
  taxYear: "2026-27",
  act: "Income-tax Act, 2025 (§123, §124, §126) from 2026-04-01; Income-tax Act, 1961 equivalents for earlier AYs",
  reviewed: "2026-12-09",
  confidence: "MEDIUM" as const,
  note: "Shipped vendor defaults from the Finance Act notifications; tenant-overridable per rule version. Employers verify against official notifications for their assessment year.",
};

export interface ChapterVIADeclarationOptions {
  caps?: ChapterVIACaps;
  regime: TaxRegime;
  /** Employee is 60+ in the relevant period (80D self cap, 80TTA vs 80TTB). */
  isSeniorSelf?: boolean;
  /** Parents 60+ (80D parents cap). The UI does not capture it yet → false. */
  areParentsSenior?: boolean;
  /** Annual basic + DA, the base for the employer-NPS 80CCD(2) ceiling. */
  basicPlusDAAnnual?: number;
  isGovernmentEmployee?: boolean;
  /** Gross total income estimate (annual), for the 80G AGTI qualifying limit:
   *  AGTI = GTI − Chapter VI-A allowed excluding 80G itself. When omitted,
   *  with-limit 80G buckets apply only their percentage (limit unenforced);
   *  both production callers (engine, Form 16) pass an estimate. */
  grossTotalIncomeAnnual?: number;
}

export type ChapterVIALineReason = "ok" | "capped" | "regime" | "ineligible";

export interface ChapterVIALine {
  section: string;
  claimed: number;
  allowed: number;
  cap: number;
  reason: ChapterVIALineReason;
}

export interface ChapterVIAResult {
  allowed: number;
  lines: ChapterVIALine[];
}

export interface ChapterVIASectionContext {
  declarations: Record<string, unknown>;
  caps: ChapterVIACaps;
  options: ChapterVIADeclarationOptions;
  isSeniorSelf: boolean;
  lines: ChapterVIALine[];
  push: (section: string, claimed: number, cap: number, allowed: number, reason: ChapterVIALineReason) => void;
  allowedByRegime: (section: string) => boolean;
}

export const round2 = (n: number) => Math.round((n + Number.EPSILON) * 100) / 100;

export const declaredAmount = (value: unknown): number =>
  typeof value === "number" && Number.isFinite(value) && value > 0 ? value : 0;
