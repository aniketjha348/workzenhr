// ---------------------------------------------------------------------------
// Labour Welfare Fund (LWF) presets — NEEDS-CA-VERIFICATION (Task 9)
//
// INTENTIONALLY EMPTY. No state rows are shipped: LWF amounts, periodicity
// (monthly / half-yearly / annual), wage ceilings and applicability vary by
// state Labour Welfare Fund rules and have NOT been verified against the
// official notifications for any state, so NO amounts may be inserted from
// secondary sources. A row may be added only after a qualified CA verifies
// the state schedule (amounts, periodicity, ceilings) and the verification
// is recorded in docs/COMPLIANCE_PAYROLL_INDIA.md ("Labour Welfare Fund
// (LWF)" section) — until then this table stays empty and tenants enable
// LWF, if their CA advises it, by setting flat monthly amounts directly in
// PayrollRule.config.lwf (see PayrollRuleConfig.lwf in ../types).
// ---------------------------------------------------------------------------

export type LwfPreset = { state: string; employeeMonthly: number; employerMonthly: number; source?: string };

/** NEEDS-CA-VERIFICATION: intentionally empty — see the block comment above. */
export const LWF_PRESETS: LwfPreset[] = [];

/** Preset for a state code, when (and only when) a CA-verified row exists. */
export function lwfPresetForState(stateCode: string | null | undefined): LwfPreset | undefined {
  if (!stateCode) return undefined;
  return LWF_PRESETS.find((p) => p.state === stateCode);
}
