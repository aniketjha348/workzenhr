import { describe, expect, test } from "bun:test";
import { normalizePayrollRuleList } from "./PayrollRules";

function rawRule(overrides: Record<string, unknown> = {}) {
  return {
    id: "rule-1",
    version: 1,
    name: "FY2026-27",
    config: JSON.stringify({
      pf: { enabled: true, employeeRate: 0.12, employerRate: 0.12, wageCeilingMonthly: 15000 },
    }),
    effectiveFrom: "2026-04-01",
    isActive: true,
    createdAt: "2026-04-01T00:00:00",
    ...overrides,
  };
}

describe("normalizePayrollRuleList", () => {
  test("string-config parse + normalize fills missing sections with defaults", () => {
    const { current, versions } = normalizePayrollRuleList([rawRule()]);
    expect(versions).toHaveLength(1);
    expect(current?.id).toBe("rule-1");
    // Stored value wins for pf...
    expect(current?.config.pf.enabled).toBe(true);
    expect(current?.config.pf.employeeRate).toBe(0.12);
    // ...and missing sections are filled by normalizeRuleConfig defaults
    // so renders dereferencing config.esi.enabled / config.tds.* never crash.
    expect(current?.config.esi.enabled).toBe(true);
    expect(current?.config.professionalTax.slabs.length).toBeGreaterThan(0);
    expect(current?.config.tds.slabs.length).toBeGreaterThan(0);
    expect(current?.config.tds.cessRate).toBeGreaterThan(0);
  });

  test("active row is current even when it is not versions[0]", () => {
    const payload = [
      rawRule({ id: "rule-2", version: 2, isActive: false }),
      rawRule({ id: "rule-1", version: 1, isActive: true }),
    ];
    const { current, versions } = normalizePayrollRuleList(payload);
    expect(versions.map((v) => v.id)).toEqual(["rule-2", "rule-1"]);
    expect(current?.id).toBe("rule-1");
  });

  test("all-inactive falls back to versions[0] (newest version first)", () => {
    const payload = [
      rawRule({ id: "rule-2", version: 2, isActive: false }),
      rawRule({ id: "rule-1", version: 1, isActive: false }),
    ];
    expect(normalizePayrollRuleList(payload).current?.id).toBe("rule-2");
  });

  test("empty payload gives { current: null, versions: [] }", () => {
    expect(normalizePayrollRuleList([])).toEqual({ current: null, versions: [] });
    expect(normalizePayrollRuleList(null)).toEqual({ current: null, versions: [] });
    expect(normalizePayrollRuleList(undefined)).toEqual({ current: null, versions: [] });
  });

  test("invalid-JSON config normalizes to defaults without throwing", () => {
    const { current } = normalizePayrollRuleList([rawRule({ config: "{not json" })]);
    expect(current).not.toBeNull();
    expect(current?.config.pf.enabled).toBe(true);
    expect(current?.config.tds.slabs.length).toBeGreaterThan(0);
  });

  test("{rows} tolerance", () => {
    const { current, versions } = normalizePayrollRuleList({ rows: [rawRule()] });
    expect(versions).toHaveLength(1);
    expect(current?.id).toBe("rule-1");
  });

  test("object config (already parsed) is tolerated", () => {
    const { current } = normalizePayrollRuleList([
      rawRule({ config: { pf: { enabled: false, employeeRate: 0.1, employerRate: 0.1, wageCeilingMonthly: 10000 } } }),
    ]);
    expect(current?.config.pf.enabled).toBe(false);
    expect(current?.config.pf.employeeRate).toBe(0.1);
  });
});
