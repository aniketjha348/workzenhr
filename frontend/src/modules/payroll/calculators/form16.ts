// WorkZen HR — Form 16 Part B computation (annual salary TDS certificate).
//
// Uses the tenant's configured slabs/standard deduction/cess and the employee's
// tax profile (regime, rent, declarations, prior employer). Section rules:
// HRA exemption (10) and Chapter VI-A apply to the OLD regime only; the
// standard deduction applies to both. The 87A rebate and surcharge come from
// the same helpers the monthly engine uses, so the certificate cannot diverge
// from the payslips.
import type { TaxProfileValues } from "@/modules/payroll/calculators/annexure-two";
import { applyRebate, applySurcharge } from "@/modules/payroll/calculators/payroll-engine";
import { CHAPTER_VIA_CAPS, computeChapterVIADeductions, slabsForAgeBand, type ChapterVIACaps } from "@/modules/payroll/calculators/chapter-vi-a";

export interface Form16RuleConfig {
  slabs: { upToAnnualIncome: number; rate: number }[];
  standardDeductionAnnual: number;
  cessRate: number;
  /** 87A rebate; omitted = no rebate. */
  rebateLimitAnnual?: number;
  rebateMaxAmount?: number;
  rebateMarginalRelief?: boolean;
  /** Surcharge bands; omitted = no surcharge. */
  surchargeSlabs?: { upToAnnualIncome: number; rate: number }[];
  marginalRelief?: boolean;
  /** Chapter VI-A caps (versioned with the rule); defaults to the shipped preset. */
  chapterVIACaps?: ChapterVIACaps;
  /** OLD-regime senior basic exemptions (₹3L / ₹5L defaults when omitted). */
  seniorBasicExemptionAnnual?: number;
  verySeniorBasicExemptionAnnual?: number;
}

export interface Form16Input {
  financialYear: string;
  employee: { name: string; code: string; pan: string | null };
  annual: {
    gross: number;
    basic: number;
    hra: number;
    allowances: number;
    pfEmployee: number;
    professionalTax: number;
    tds: number;
  };
  profile: TaxProfileValues;
  rule: Form16RuleConfig;
  /** Employee 60+ during the FY (80D self cap, 80TTA vs 80TTB, ₹3L basic exemption). */
  isSeniorSelf?: boolean;
  /** Employee 80+ during the FY (₹5L basic exemption, old regime). */
  isVerySeniorSelf?: boolean;
}

export interface Form16Computation {
  regime: "NEW" | "OLD";
  grossSalary: number;
  hraExempt: number;
  totalExemptions: number;
  standardDeduction: number;
  professionalTax: number;
  incomeFromSalary: number;
  chapterVIA: { section: string; amount: number }[];
  totalChapterVIA: number;
  priorEmployerIncome: number;
  otherIncome: number;
  housePropertyLoss: number;
  totalIncome: number;
  taxBeforeRebate: number;
  rebate: number;
  taxAfterRebate: number;
  surcharge: number;
  cess: number;
  totalTax: number;
  tdsCurrentEmployer: number;
  tdsPriorEmployer: number;
  balancePayable: number;
}

/** HRA exemption u/s 10(13A): least of HRA received, rent − 10% basic, 50/40% basic. */
export function hraExemption(input: {
  basic: number;
  hraReceived: number;
  rentPaid: number;
  metro: boolean;
}): number {
  if (input.rentPaid <= 0 || input.hraReceived <= 0) return 0;
  const rentRule = Math.max(0, input.rentPaid - 0.1 * input.basic);
  const pctRule = input.basic * (input.metro ? 0.5 : 0.4);
  return Math.max(0, Math.round(Math.min(input.hraReceived, rentRule, pctRule)));
}

/** Progressive slab tax (same slab semantics as the payroll engine). */
export function progressiveTax(income: number, slabs: { upToAnnualIncome: number; rate: number }[]): number {
  const sorted = [...slabs].sort((a, b) => a.upToAnnualIncome - b.upToAnnualIncome);
  let tax = 0;
  let previous = 0;
  for (const slab of sorted) {
    if (income > previous) tax += (Math.min(income, slab.upToAnnualIncome) - previous) * slab.rate;
    previous = slab.upToAnnualIncome;
    if (income <= slab.upToAnnualIncome) break;
  }
  return Math.max(0, tax);
}

export function computeForm16(input: Form16Input): Form16Computation {
  const { annual, profile, rule } = input;
  const isNew = profile.regime === "NEW";

  const hraExempt = isNew
    ? 0
    : hraExemption({
        basic: annual.basic,
        hraReceived: annual.hra,
        rentPaid: profile.rentPaidAnnual,
        metro: profile.metroCity,
      });
  const standardDeduction = Math.min(rule.standardDeductionAnnual, Math.max(0, annual.gross - hraExempt));
  const professionalTax = isNew ? 0 : annual.professionalTax;
  const incomeFromSalary = Math.max(0, annual.gross - hraExempt - standardDeduction - professionalTax);

  const chapterVIAResult = computeChapterVIADeductions(profile.declarations, {
    caps: rule.chapterVIACaps ?? CHAPTER_VIA_CAPS,
    regime: isNew ? "NEW" : "OLD",
    isSeniorSelf: input.isSeniorSelf,
    basicPlusDAAnnual: annual.basic,
    // GTI for the 80G AGTI qualifying limit (VI-A itself is netted inside
    // computeChapterVIADeductions).
    grossTotalIncomeAnnual:
      incomeFromSalary + profile.otherIncome + profile.priorEmployerIncome - profile.housePropertyLoss,
  });
  const chapterVIA = chapterVIAResult.lines
    .filter((line) => line.allowed > 0)
    .map((line) => ({ section: line.section, amount: line.allowed }))
    .sort((a, b) => a.section.localeCompare(b.section));
  const totalChapterVIA = chapterVIAResult.allowed;

  const totalIncome = Math.max(
    0,
    incomeFromSalary + profile.otherIncome + profile.priorEmployerIncome - profile.housePropertyLoss - totalChapterVIA
  );
  // OLD-regime senior citizens certify against the ₹3L/₹5L basic exemption,
  // matching the monthly engine's slab selection.
  const effectiveSlabs =
    !isNew && (input.isSeniorSelf || input.isVerySeniorSelf)
      ? slabsForAgeBand(rule.slabs, input.isVerySeniorSelf ? "VERY_SENIOR" : "SENIOR", {
          senior: rule.seniorBasicExemptionAnnual,
          verySenior: rule.verySeniorBasicExemptionAnnual,
        })
      : rule.slabs;
  const taxBeforeRebate = Math.round(progressiveTax(totalIncome, effectiveSlabs));
  const { rebate: rebateRaw, tax: taxAfterRebateRaw } = applyRebate({
    taxable: totalIncome,
    tax: taxBeforeRebate,
    limitAnnual: rule.rebateLimitAnnual ?? 0,
    maxRebate: rule.rebateMaxAmount ?? 0,
    marginalRelief: rule.rebateMarginalRelief === true,
  });
  const rebate = Math.round(rebateRaw);
  const taxAfterRebate = Math.round(taxAfterRebateRaw);
  // Surcharge + marginal relief — same helper the monthly engine uses, so the
  // certificate and the payslips cannot diverge.
  const { surcharge: surchargeRaw, tax: taxWithSurcharge } = applySurcharge({
    taxable: totalIncome,
    baseTax: taxAfterRebate,
    slabs: effectiveSlabs,
    surchargeSlabs: rule.surchargeSlabs ?? [],
    marginalRelief: rule.marginalRelief !== false,
  });
  const surcharge = Math.round(surchargeRaw);
  const cess = Math.round(taxWithSurcharge * rule.cessRate);
  const totalTax = taxAfterRebate + surcharge + cess;
  const tdsPriorEmployer = profile.priorEmployerTds;

  return {
    regime: profile.regime,
    grossSalary: Math.round(annual.gross),
    hraExempt,
    totalExemptions: hraExempt,
    standardDeduction,
    professionalTax,
    incomeFromSalary,
    chapterVIA,
    totalChapterVIA,
    priorEmployerIncome: profile.priorEmployerIncome,
    otherIncome: profile.otherIncome,
    housePropertyLoss: profile.housePropertyLoss,
    totalIncome,
    taxBeforeRebate,
    rebate,
    taxAfterRebate,
    surcharge,
    cess,
    totalTax,
    tdsCurrentEmployer: Math.round(annual.tds),
    tdsPriorEmployer: Math.round(tdsPriorEmployer),
    balancePayable: totalTax - Math.round(annual.tds) - Math.round(tdsPriorEmployer),
  };
}
