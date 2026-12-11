import { describe, expect, test } from "bun:test";
import { DEFAULT_PAYROLL_RULE_CONFIG } from "./payroll-engine-config";
import { computePayslip } from "./payroll-engine-core";

// Task 10 (C1) FE mirror of the Java capped-PF oracle: pfWages capped at the
// wage ceiling (no voluntary higher-wage election exists). Derivation with
// the shipped FE default config (PF ceiling 15,000, 12%/12%, PT top slab 200,
// wages-50 off): basic 50,000 + HRA 20,000 → gross 70,000; pfWages =
// min(50,000, 15,000) = 15,000 → PF 12% × 15,000 = 1,800 per share; EPS wages
// 15,000; EDLI 0.5% × 15,000 = 75; TDS 0 (annual 840,000 − 75,000 std =
// 765,000 ≤ 12L rebate, fully rebated); net = 70,000 − 1,800 − 200 = 68,000.
describe("computePayslip PF wage ceiling (Task 10 C1)", () => {
  test("caps pfWages and both shares at the wage ceiling", () => {
    const c = computePayslip({
      salary: { basicMonthly: 50000, hraMonthly: 20000, otherAllowancesMonthly: 0, variablePayMonthly: 0 },
      config: DEFAULT_PAYROLL_RULE_CONFIG,
      workingDays: 22,
      paidDays: 22,
    });
    expect(c.gross).toBe(70000);
    expect(c.pfWages).toBe(15000);
    expect(c.epsWages).toBe(15000);
    expect(c.pfEmployee).toBe(1800);
    expect(c.employerPf).toBe(1800);
    expect(c.edli).toBe(75);
    expect(c.net).toBe(68000);
  });

  test("zero ceiling is the uncapped escape hatch for PF shares", () => {
    const c = computePayslip({
      salary: { basicMonthly: 50000, hraMonthly: 0, otherAllowancesMonthly: 0, variablePayMonthly: 0 },
      config: {
        ...DEFAULT_PAYROLL_RULE_CONFIG,
        pf: { ...DEFAULT_PAYROLL_RULE_CONFIG.pf, wageCeilingMonthly: 0 },
      },
      workingDays: 22,
      paidDays: 22,
    });
    // pfWages uncapped (12% × 50,000 = 6,000); EPS/EDLI unchanged as today
    // (min(pfWages, ceiling) = 0).
    expect(c.pfWages).toBe(50000);
    expect(c.pfEmployee).toBe(6000);
    expect(c.employerPf).toBe(6000);
    expect(c.epsWages).toBe(0);
    expect(c.edli).toBe(0);
  });

  test("undefined ceiling mirrors BE orZero: uncapped shares, eps/edli 0, no NaN", () => {
    const c = computePayslip({
      salary: { basicMonthly: 50000, hraMonthly: 0, otherAllowancesMonthly: 0, variablePayMonthly: 0 },
      config: {
        ...DEFAULT_PAYROLL_RULE_CONFIG,
        pf: { ...DEFAULT_PAYROLL_RULE_CONFIG.pf, wageCeilingMonthly: undefined as unknown as number },
      },
      workingDays: 22,
      paidDays: 22,
    });
    expect(c.pfWages).toBe(50000);
    expect(c.pfEmployee).toBe(6000);
    expect(c.employerPf).toBe(6000);
    expect(c.epsWages).toBe(0);
    expect(c.edli).toBe(0);
    for (const v of Object.values(c)) {
      if (typeof v === "number") expect(Number.isNaN(v)).toBe(false);
    }
  });
});
