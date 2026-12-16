// Payroll-engine TDS estimation: annualised tax with YTD true-up (split from payroll-engine.ts).

import type { PayrollRuleConfig } from "@/modules/payroll/types";
import { CHAPTER_VIA_CAPS, computeChapterVIADeductions, slabsForAgeBand } from "./chapter-vi-a";
import { DEFAULT_PAYROLL_RULE_CONFIG } from "./payroll-engine-config";
import { round } from "./payroll-engine-shared";
import { applyRebate, applySurcharge, progressiveTax } from "./payroll-engine-tax";

export interface ComputeTdsInput {
  config: PayrollRuleConfig;
  gross: number;
  basic: number;
  hra: number;
  professionalTax: number;
  ytd?: {
    gross: number;
    tds: number;
    remainingMonths: number;
    /** PT already withheld this FY (for the PT annual cap). */
    pt?: number;
    /** Basic already paid this FY. */
    basic?: number;
    /** HRA already paid this FY. */
    hra?: number;
  };
  taxProfile?: {
    regime: "NEW" | "OLD";
    rentPaidAnnual: number;
    metroCity: boolean;
    chapterVIAAnnual: number;
    /** Raw declarations by section. When present, Chapter VI-A is re-capped
     *  from the rule's statutory caps instead of the pre-summed total. */
    declarations?: Record<string, number>;
    /** Employee is 60+ this period (80D self cap, 80TTA vs 80TTB, senior basic exemption). */
    isSeniorSelf?: boolean;
    /** Employee is 80+ this period (very-senior basic exemption ₹5L, OLD regime). */
    isVerySeniorSelf?: boolean;
    /** Special-rate income (excluded from the 87A threshold test). */
    specialRateIncomeAnnual?: number;
    priorEmployerIncome: number;
    priorEmployerTds: number;
    housePropertyLoss: number;
    /** Other income (e.g. interest/rent) included in taxable income, as in Form 16. */
    otherIncome?: number;
  };
}

export function computeTds(input: ComputeTdsInput): number {
  const { config, gross, basic, hra, professionalTax } = input;
  // TDS — annualised estimation with optional year-to-date true-up
  let tds = 0;
  if (config.tds.enabled && gross > 0) {
    const ytd = input.ytd;
    const remainingMonths = ytd ? Math.max(1, Math.min(12, ytd.remainingMonths)) : 12;
    // Prior months' earnings are in ytd.gross; project the current month over
    // the months left in the financial year.
    const annualGross = ytd ? ytd.gross + gross * remainingMonths : gross * 12;
    const profile = input.taxProfile;
    const isOld = profile?.regime === "OLD";
    // OLD regime only: HRA exemption (10(13A)), Chapter VI-A and PT 16(iii).
    // Same annualisation as annualGross: prior months from YTD, the rest
    // projected at this month's rate. Projecting only the remaining months
    // while gross covered the whole year collapsed the HRA exemption to one
    // month's worth in March and under-deducted PT, spiking the last months.
    const annualBasic = ytd ? (ytd.basic ?? 0) + basic * remainingMonths : basic * 12;
    const annualHra = ytd ? (ytd.hra ?? 0) + hra * remainingMonths : hra * 12;
    const hraExempt =
      isOld && profile
        ? Math.max(
            0,
            Math.min(
              annualHra,
              Math.max(0, profile.rentPaidAnnual - 0.1 * annualBasic),
              annualBasic * (profile.metroCity ? 0.5 : 0.4)
            )
          )
        : 0;
    const ptAnnual = isOld ? (ytd?.pt ?? 0) + professionalTax * remainingMonths : 0;
    // Regime selects the whole schedule — standard deduction AND slabs —
    // not just the exemptions below. OLD defaults to the statutory old-regime
    // schedule when a stored config predates the old* fields.
    const standardDeduction = isOld
      ? (config.tds.oldStandardDeductionAnnual ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.oldStandardDeductionAnnual ?? 0)
      : config.tds.standardDeductionAnnual;
    const chapterVIA = profile?.declarations
      ? computeChapterVIADeductions(profile.declarations, {
          caps: config.tds.chapterVIACaps ?? CHAPTER_VIA_CAPS,
          regime: isOld ? "OLD" : "NEW",
          isSeniorSelf: profile.isSeniorSelf,
          basicPlusDAAnnual: annualBasic,
          // GTI estimate for the 80G qualifying limit, mirroring Form 16:
          // income from salary (annual gross less HRA exemption, standard
          // deduction and PT) plus other/prior income less house-property loss.
          grossTotalIncomeAnnual:
            annualGross -
            hraExempt -
            standardDeduction -
            ptAnnual +
            (profile?.priorEmployerIncome ?? 0) +
            (profile?.otherIncome ?? 0) -
            (profile?.housePropertyLoss ?? 0),
        }).allowed
      : isOld
        ? Math.max(0, profile?.chapterVIAAnnual ?? 0)
        : 0;
    const baseSlabs = isOld
      ? (config.tds.oldSlabs ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.oldSlabs ?? config.tds.slabs)
      : config.tds.slabs;
    // OLD-regime senior citizens get the higher basic exemption (₹3L/₹5L)
    // in place of the general ₹2.5L nil band.
    const taxSlabs =
      isOld && (profile?.isSeniorSelf || profile?.isVerySeniorSelf)
        ? slabsForAgeBand(baseSlabs, profile.isVerySeniorSelf ? "VERY_SENIOR" : "SENIOR", {
            senior: config.tds.seniorBasicExemptionAnnual,
            verySenior: config.tds.verySeniorBasicExemptionAnnual,
          })
        : baseSlabs;
    const taxable = Math.max(
      0,
      annualGross -
        standardDeduction -
        hraExempt -
        chapterVIA -
        ptAnnual -
        (profile?.housePropertyLoss ?? 0) +
        (profile?.priorEmployerIncome ?? 0) +
        (profile?.otherIncome ?? 0)
    );
    const surchargeSlabs = isOld
      ? (config.tds.oldSurchargeSlabs ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.oldSurchargeSlabs ?? [])
      : (config.tds.surchargeSlabs ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.surchargeSlabs ?? []);
    const rebateLimit = isOld
      ? (config.tds.oldRebateLimitAnnual ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.oldRebateLimitAnnual ?? 0)
      : (config.tds.rebateLimitAnnual ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.rebateLimitAnnual ?? 0);
    const rebateMax = isOld
      ? (config.tds.oldRebateMaxAmount ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.oldRebateMaxAmount ?? 0)
      : (config.tds.rebateMaxAmount ?? DEFAULT_PAYROLL_RULE_CONFIG.tds.rebateMaxAmount ?? 0);
    const { tax: taxAfterRebate } = applyRebate({
      taxable,
      tax: progressiveTax(taxable, taxSlabs),
      limitAnnual: rebateLimit,
      maxRebate: rebateMax,
      // The marginal relief above the limit is a NEW-regime proviso; the OLD
      // regime simply loses the rebate once total income crosses ₹5L.
      marginalRelief: !isOld && config.tds.rebateMarginalRelief !== false,
      // Special-rate income never counts for the 87A threshold/marginal relief.
      excludedIncome: profile?.specialRateIncomeAnnual ?? 0,
    });
    const { tax: taxWithSurcharge } = applySurcharge({
      taxable,
      baseTax: taxAfterRebate,
      slabs: taxSlabs,
      surchargeSlabs,
      marginalRelief: config.tds.marginalRelief !== false,
    });
    const annualTax = taxWithSurcharge * (1 + config.tds.cessRate);
    tds = ytd
      ? Math.max(0, round((annualTax - ytd.tds - (profile?.priorEmployerTds ?? 0)) / remainingMonths))
      : round(annualTax / 12);
  }
  return tds;
}
