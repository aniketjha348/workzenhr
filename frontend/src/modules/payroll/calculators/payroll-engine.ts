// Payroll engine (entry point preserved; split into config/shared/tax/earnings/TDS/core/summary files).

export { DEFAULT_PAYROLL_RULE_CONFIG, normalizeRuleConfig } from "./payroll-engine-config";
export type { PayslipComputation, SalaryInput } from "./payroll-engine-shared";
export { applyRebate, applySurcharge } from "./payroll-engine-tax";
export { computePayslip } from "./payroll-engine-core";
export { summarizePayslips, workingDaysForMonth } from "./payroll-engine-summary";
