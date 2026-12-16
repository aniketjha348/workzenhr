// Payroll-engine earnings bases: legacy 4-bucket and salary-component modes (split from payroll-engine.ts).

import type { PayrollComponentLine } from "@/modules/payroll/types";
import { nonNeg, round, type SalaryInput } from "./payroll-engine-shared";

export function computeEarningsBases(
  input: { salary: SalaryInput; components?: PayrollComponentLine[] },
  ratio: number
): {
  basic: number;
  hra: number;
  allowances: number;
  variablePay: number;
  gross: number;
  pfBase: number;
  esiBase: number;
  bonusWageFull: number;
  basicFull: number;
  componentDeductions: number;
  employerContributions: number;
} {
  const { salary } = input;
  // Earnings bases. Component mode (input.components present) derives every
  // aggregate from the evaluated lines, each prorated by the SAME ratio and
  // whole-rupee rounding as the legacy buckets below, so lines synthesised
  // from the 4 default buckets reproduce the legacy payslip exactly.
  // Legacy mode keeps the original 4-bucket arithmetic untouched.
  const componentMode = input.components !== undefined;
  let basic = 0;
  let hra = 0;
  let allowances = 0;
  let variablePay = 0;
  let gross = 0;
  // Statutory wage bases (prorated), replaced only in component mode.
  let pfBase = 0;
  let esiBase = 0;
  // Bonus wage on the FULL-MONTH flagged sum (eligibility + capped accrual
  // are computed from it and prorated once — see the bonus block below).
  let bonusWageFull = 0;
  // Full-month BASIC amount: the legacy bonus gate (basicMonthly > 0)
  // translated to component mode.
  let basicFull = 0;
  let componentDeductions = 0;
  let employerContributions = 0;
  if (componentMode) {
    for (const line of input.components ?? []) {
      const full = nonNeg(line.amount);
      const prorated = round(full * ratio);
      if (line.inPfWage) pfBase += prorated;
      if (line.inEsiWage) esiBase += prorated;
      if (line.inBonusWage) bonusWageFull += full;
      switch (line.key.toUpperCase()) {
        case "BASIC":
          basic += prorated;
          basicFull += full;
          break;
        case "HRA":
          hra += prorated;
          break;
        case "OTHER_ALLOWANCES":
          allowances += prorated;
          break;
        case "VARIABLE_PAY":
          variablePay += prorated;
          break;
        default:
          break;
      }
      if (line.category === "EARNING") gross += prorated;
      else if (line.category === "DEDUCTION") componentDeductions += prorated;
      else if (line.category === "EMPLOYER_CONTRIBUTION") employerContributions += prorated;
      // BENEFIT / REIMBURSEMENT / INFO (and unknown categories): no v1
      // effect on gross, net or employerCost (INFO is informational).
    }
  } else {
    basic = round(nonNeg(salary.basicMonthly) * ratio);
    hra = round(nonNeg(salary.hraMonthly) * ratio);
    allowances = round(nonNeg(salary.otherAllowancesMonthly) * ratio);
    variablePay = round(nonNeg(salary.variablePayMonthly) * ratio);
    gross = basic + hra + allowances + variablePay;
    pfBase = basic;
    esiBase = gross;
    bonusWageFull = nonNeg(salary.basicMonthly) + nonNeg(salary.otherAllowancesMonthly);
    basicFull = nonNeg(salary.basicMonthly);
  }
  return { basic, hra, allowances, variablePay, gross, pfBase, esiBase, bonusWageFull, basicFull, componentDeductions, employerContributions };
}
