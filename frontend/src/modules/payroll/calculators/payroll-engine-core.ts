// Payroll-engine core payslip computation (split from payroll-engine.ts).

import type { PayrollComponentLine, PayrollRuleConfig } from "@/modules/payroll/types";
import { computeEarningsBases } from "./payroll-engine-earnings";
import { EDLI_RATE, nonNeg, round, type PayslipComputation, type SalaryInput } from "./payroll-engine-shared";
import { computeTds } from "./payroll-engine-tds";
import { ptFor } from "./payroll-engine-tax";
import { februaryPtAmount } from "./statutory-presets";

/**
 * Compute a monthly payslip.
 * Earnings are pro-rated by paidDays/workingDays (LOP reduces pay).
 * PF applies on (pro-rated) basic capped at the statutory wage ceiling.
 * ESI applies when monthly gross is within the threshold.
 */
export function computePayslip(input: {
  salary: SalaryInput;
  config: PayrollRuleConfig;
  workingDays: number;
  paidDays: number;
  /** Working days inside the employee's payable window (join/exit ∩ period).
   *  When provided, lopDays = payableDays − paidDays (days before joining /
   *  after exit are NOT LOP). Falls back to workingDays − paidDays. */
  payableDays?: number;
  otherDeductions?: number;
  /** Financial-year TDS context for a true-up. When present, monthly TDS is
   *  (projected annual tax − TDS already withheld) spread over the remaining
   *  months instead of a flat annual/12 (avoids joiner/leaver over-withholding).
   *  `basic`/`hra` are the prior months' wage bases: they keep the HRA
   *  exemption, the 80CCD(2) ceiling and the PT deduction on the same
   *  full-year basis as `gross` (without them a March true-up would treat the
   *  year as one month long for every deduction). */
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
  /** Period month (1–12) the payslip is for — enables the February PT amount
   *  when the tenant configures one (e.g. Maharashtra). Absent = slab amount. */
  periodMonth?: number;
  /** PF-trust employee: statutory PF/EDLI is not deducted here (the trust runs it). */
  pfExempt?: boolean;
  /** Salary-component lines (Task 6b): FULL-MONTH evaluated amounts. When
   *  present they replace the legacy 4-bucket bases entirely — gross =
   *  Σ EARNING prorated; pfBase/esiBase = Σ flagged lines prorated; bonus
   *  wage from the FULL-MONTH flagged sum; basic/hra/allowances/variablePay
   *  outputs map by key BASIC/HRA/OTHER_ALLOWANCES/VARIABLE_PAY; DEDUCTION
   *  lines add to otherDeductions; EMPLOYER_CONTRIBUTION lines add to
   *  employerContributions (employerCost only); BENEFIT/REIMBURSEMENT/INFO
   *  lines have no v1 effect. Absent = legacy path, byte-identical. An
   *  empty array is component mode with zero earnings (not legacy). */
  components?: PayrollComponentLine[];
  /** Employee tax profile for the FY: regime, exemptions, declarations, prior employer. */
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
}): PayslipComputation {
  const { config, workingDays, paidDays } = input;
  const safeWorkingDays = workingDays > 0 ? workingDays : 1;
  const paidSafe = Math.max(0, Math.min(paidDays, safeWorkingDays));
  const ratio = paidSafe / safeWorkingDays;

  const {
    basic,
    hra,
    allowances,
    variablePay,
    gross,
    pfBase,
    esiBase,
    bonusWageFull,
    basicFull,
    componentDeductions,
    employerContributions,
  } = computeEarningsBases(input, ratio);

  // Provident Fund. Task 10 (C1): pfWages itself is capped at the wage
  // ceiling (no voluntary higher-wage election exists), so both 12% shares
  // apply to min(pfBaseWages, ceiling); EPS (and EDLI on it) track the same
  // capped wage. A ceiling of 0/absent is the uncapped escape hatch for the
  // PF shares; EPS/EDLI below are unchanged.
  //
  // Wages-50% rule (both modes): when enabled, the PF wage is floored at
  // 50% of (prorated) gross — pfBaseWages = max(pfBase, round(0.5 × gross))
  // — before the ceiling cap above. pfBase is
  // legacy basic (prorated) or the Σ inPfWage component sum. Disabled,
  // pfBaseWages is exactly pfBase, so the legacy gate `basic > 0` is
  // preserved as `pfBaseWages > 0`; with the rule on and pfBase = 0 but
  // gross > 0, PF applies on the 50% floor (the rule's point).
  const pfBaseWages = Math.max(pfBase, config.wages50?.enabled ? round(0.5 * gross) : 0);
  let pfWages = 0;
  let epsWages = 0;
  let pfEmployee = 0;
  let employerPf = 0;
  let edli = 0;
  if (config.pf.enabled && pfBaseWages > 0 && !input.pfExempt) {
    const ceiling = config.pf.wageCeilingMonthly;
    pfWages = ceiling != null && ceiling > 0 ? Math.min(pfBaseWages, ceiling) : pfBaseWages;
    // BE mirror (PayrollEngineCore): epsWages = min(pfWages, orZero(ceiling))
    // — an absent/null ceiling is 0 here (EPS/EDLI base 0), never NaN.
    epsWages = Math.min(pfWages, ceiling ?? 0);
    pfEmployee = round(pfWages * config.pf.employeeRate);
    // Total employer PF. The EPS share (8.33% of epsWages) is a diversion of
    // this amount, not an addition to it — the ECR splits it out.
    employerPf = round(pfWages * config.pf.employerRate);
    edli = round(epsWages * EDLI_RATE);
  }

  // ESI — applies only under the gross threshold. Both shares round UP to the
  // next rupee (Rule 19(1), Social Security (Central) Rules 2026): nearest-
  // rupee rounding under-deducted ₹1 per share whenever the fraction was not
  // exactly .5, so the payslip disagreed with the ESIC challan. In component
  // mode the threshold and the wage both test esiBase (Σ inEsiWage prorated);
  // the Wages-50% floor does NOT apply to ESI in v1.
  let esiWages = 0;
  let esiEmployee = 0;
  let employerEsi = 0;
  if (config.esi.enabled && esiBase > 0 && esiBase <= config.esi.grossThresholdMonthly) {
    esiWages = esiBase;
    esiEmployee = Math.ceil(esiBase * config.esi.employeeRate);
    employerEsi = Math.ceil(esiBase * config.esi.employerRate);
  }

  // Professional Tax — slab based on monthly gross, with optional February
  // amount (Maharashtra-style) and optional annual cap trued up against YTD PT.
  let professionalTax = 0;
  if (config.professionalTax.enabled) {
    const ptCfg = config.professionalTax;
    let amount = ptFor(gross, ptCfg.slabs);
    if (input.periodMonth === 2) {
      amount = februaryPtAmount(amount, ptCfg.slabs, ptCfg.februaryAmount);
    }
    if (ptCfg.annualCap != null && amount > 0) {
      const capRemaining = Math.max(0, nonNeg(ptCfg.annualCap) - nonNeg(input.ytd?.pt ?? 0));
      amount = Math.min(amount, capRemaining);
    }
    professionalTax = amount;
  }

  // Labour Welfare Fund (LWF) — FLAT monthly amounts from config, with NO
  // proration in v1 (a half-month payslip deducts the full configured
  // amount). Limitation: several state LWF schedules are half-yearly or
  // annual, or carry wage ceilings, which this flat-monthly shape cannot
  // express — a tenant that enables LWF sets the per-month amounts its CA
  // advises for its state. No statutory amounts ship with the product
  // (presets intentionally empty, NEEDS-CA-VERIFICATION). Employee share
  // joins totalDeductions below; employer share joins employerCost via
  // summarizePayslips. Disabled/absent = 0/0 (legacy behaviour, both modes).
  const lwf = config.lwf?.enabled ? round(nonNeg(config.lwf.employeeMonthly ?? 0)) : 0;
  const lwfEmployer = config.lwf?.enabled ? round(nonNeg(config.lwf.employerMonthly ?? 0)) : 0;

  const tds = computeTds({
    config,
    gross,
    basic,
    hra,
    professionalTax,
    ytd: input.ytd,
    taxProfile: input.taxProfile,
  });

  // Component DEDUCTION lines fold into otherDeductions (component mode
  // only; 0 in legacy mode) so the persisted decomposition
  // total = pf+esi+tds+pt+lwf+other and the payslip shape stay intact.
  // Note the mark-paid loan recovery budgets against the
  // persisted otherDeductions — with deduction components the budget
  // includes them (see payroll-run-computation notes).
  const otherDeductions = round(nonNeg(input.otherDeductions ?? 0)) + componentDeductions;
  const totalDeductions =
    pfEmployee + esiEmployee + tds + professionalTax + lwf + otherDeductions;
  const net = gross - totalDeductions;

  // Gratuity — employer provision on pro-rated basic (config-driven rate).
  const gratuityProvision =
    config.gratuity?.enabled && basic > 0 ? round(basic * config.gratuity.provisionRate) : 0;

  // Statutory bonus (Payment of Bonus Act) — employer cost, paid as an annual
  // bonus; computed here as the monthly accrual. Eligibility is tested on the
  // UNPRORATED monthly wage (basic + allowances): testing the pro-rated wage
  // made eligibility flip for mid-period joiners (a ₹22,000-wage employee
  // joining mid-month looked like an ₹11,000-wage employee and wrongly
  // qualified), and the cap saturated so a half-month joiner accrued the
  // same bonus as a full-month employee. The amount is the capped
  // unprorated wage × rate × proration ratio (applied exactly once).
  // Component mode mirrors this on the full-month flagged sum
  // (bonusWageFull = Σ inBonusWage full amounts; gate basicFull = BASIC-key
  // full amount, the legacy basicMonthly > 0 gate), prorated once via ratio.
  let statutoryBonus = 0;
  const sb = config.statutoryBonus;
  if (sb?.enabled && basicFull > 0) {
    if (bonusWageFull <= sb.eligibilityWageMonthly) {
      const bonusBase = Math.min(bonusWageFull, sb.calculationWageCapMonthly) * ratio;
      const rate = sb.minRate; // monthly accrual at the statutory minimum rate
      statutoryBonus = round(bonusBase * rate);
    }
  }

  return {
    workingDays: safeWorkingDays,
    paidDays: paidSafe,
    lopDays:
      input.payableDays != null
        ? Math.max(0, Math.min(input.payableDays, safeWorkingDays) - paidSafe)
        : safeWorkingDays - paidSafe,
    basic,
    hra,
    allowances,
    variablePay,
    gross,
    pfEmployee,
    esiEmployee,
    tds,
    professionalTax,
    lwf,
    lwfEmployer,
    otherDeductions,
    totalDeductions,
    net,
    employerPf,
    employerEsi,
    pfWages,
    epsWages,
    esiWages,
    edli,
    gratuityProvision,
    statutoryBonus,
    employerContributions,
  };
}
