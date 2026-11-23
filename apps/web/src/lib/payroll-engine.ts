export type {
  SalaryComponentInput,
  StructureInput,
  StatutoryConfigs,
  Line,
  PayslipComputation,
} from "./payroll-engine/components"
export type { RuleRowLike } from "./payroll-engine/statutory"
export { pickEffectiveRules, unworkedDaysForPeriod } from "./payroll-engine/statutory"
export { computePayslip } from "./payroll-engine/engine"
