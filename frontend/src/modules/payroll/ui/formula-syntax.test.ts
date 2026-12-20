import { describe, expect, test } from "bun:test";

import { validatePayrollFormula } from "./formula-syntax";

describe("validatePayrollFormula", () => {
  test("accepts built-in variables, arithmetic and earlier component keys", () => {
    expect(validatePayrollFormula("BASIC * 0.5", []).ok).toBe(true);
    expect(validatePayrollFormula("MIN(GROSS, CTC) - RUNNING", []).ok).toBe(true);
    expect(validatePayrollFormula("HRA + 1000", ["HRA"]).ok).toBe(true);
    expect(validatePayrollFormula("(basic + hra) / 2", ["HRA"]).ok).toBe(true);
  });

  test("accepts comparisons and IF with three arguments", () => {
    expect(validatePayrollFormula("IF(GROSS > 50000, BASIC * 0.1, 0)", []).ok).toBe(true);
    expect(validatePayrollFormula("IF(BASIC >= 20000, 1, 0)", []).ok).toBe(true);
  });

  test("rejects unknown variables, including later lines", () => {
    const missing = validatePayrollFormula("BASIC + HRA", []);
    expect(missing.ok).toBe(false);
    if (!missing.ok) expect(missing.error).toContain("HRA");
    expect(validatePayrollFormula("UNKNOWN + 1", ["HRA"]).ok).toBe(false);
  });

  test("rejects bad syntax, bad functions and wrong argument counts", () => {
    expect(validatePayrollFormula("", []).ok).toBe(false);
    expect(validatePayrollFormula("BASIC *", []).ok).toBe(false);
    expect(validatePayrollFormula("(BASIC + 1", []).ok).toBe(false);
    expect(validatePayrollFormula("BASIC 1", []).ok).toBe(false);
    expect(validatePayrollFormula("ROUND(BASIC)", []).ok).toBe(false);
    expect(validatePayrollFormula("MIN(BASIC)", []).ok).toBe(false);
    expect(validatePayrollFormula("IF(BASIC, 1)", []).ok).toBe(false);
    expect(validatePayrollFormula("BASIC; 1", []).ok).toBe(false);
  });
});
