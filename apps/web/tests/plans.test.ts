import { describe, expect, test } from "bun:test"
import {
  MODULES,
  PLANS,
  planByCode,
  effectiveModulesForPlan,
  moduleForPermission,
  ALL_MODULE_KEYS,
  TRIAL_DAYS,
} from "../src/lib/plans"

describe("module catalog", () => {
  test("every module has a non-negative per-employee price", () => {
    for (const m of MODULES) expect(m.priceMonthly).toBeGreaterThanOrEqual(0)
  })

  test("plan price equals the sum of its module prices (composable pricing)", () => {
    for (const p of PLANS) {
      const sum = p.modules.reduce((s, key) => {
        const m = MODULES.find((x) => x.key === key)
        if (!m) throw new Error(`unknown module ${key} in plan ${p.code}`)
        return s + m.priceMonthly
      }, 0)
      expect(p.priceMonthly).toBe(sum)
    }
  })

  test("annual price is 10x monthly (2 months free)", () => {
    for (const p of PLANS) expect(p.priceAnnual).toBe(p.priceMonthly * 10)
  })
})

describe("tier structure", () => {
  test("Starter is free, capped at 10 employees, core modules only", () => {
    const s = planByCode("STARTER")!
    expect(s.priceMonthly).toBe(0)
    expect(s.maxEmployees).toBe(10)
    expect(s.modules).toEqual(["core"])
  })

  test("Professional is market-parity ₹45 with payroll but without ATS/performance", () => {
    const p = planByCode("PROFESSIONAL")!
    expect(p.priceMonthly).toBe(45)
    expect(p.modules).toContain("payroll")
    expect(p.modules).not.toContain("recruitment")
    expect(p.modules).not.toContain("performance")
  })

  test("Business adds recruitment and performance at ₹75", () => {
    const b = planByCode("BUSINESS")!
    expect(b.priceMonthly).toBe(75)
    expect(b.modules).toContain("recruitment")
    expect(b.modules).toContain("performance")
  })

  test("the catalog sells exactly three tiers, none of them vapourware", () => {
    expect(PLANS.map((p) => p.code)).toEqual(["STARTER", "PROFESSIONAL", "BUSINESS"])
    // SSO/SCIM and a dedicated success/SLA module are not implemented, so they
    // must not be sold. Re-add only when the feature actually ships.
    expect(PLANS.some((p) => p.modules.includes("sso"))).toBe(false)
    expect(PLANS.some((p) => p.modules.includes("care"))).toBe(false)
  })

  test("no plan advertises a trial; Starter is free forever", () => {
    expect(planByCode("STARTER")!.trialDays).toBe(0)
    expect(planByCode("PROFESSIONAL")!.trialDays).toBe(0)
    expect(planByCode("BUSINESS")!.trialDays).toBe(0)
    expect(TRIAL_DAYS).toBe(0)
  })

  test("each tier is a strict superset of the previous tier's modules", () => {
    for (let i = 1; i < PLANS.length; i++) {
      for (const m of PLANS[i - 1].modules) expect(PLANS[i].modules).toContain(m)
    }
  })
})

describe("effective modules (gating)", () => {
  test("Starter excludes paid modules", () => {
    const mods = effectiveModulesForPlan("STARTER", "ACTIVE")
    expect(mods).toContain("core")
    expect(mods).not.toContain("payroll")
    expect(mods).not.toContain("reports")
    expect(mods).not.toContain("recruitment")
    expect(mods).not.toContain("performance")
  })

  test("Professional includes payroll + reports, excludes ATS/performance", () => {
    const mods = effectiveModulesForPlan("PROFESSIONAL", "ACTIVE")
    expect(mods).toContain("payroll")
    expect(mods).toContain("reports")
    expect(mods).not.toContain("recruitment")
    expect(mods).not.toContain("performance")
  })

  test("trialing tenants get the full module set on any plan", () => {
    expect(effectiveModulesForPlan("STARTER", "TRIALING")).toEqual(ALL_MODULE_KEYS)
    expect(effectiveModulesForPlan("PROFESSIONAL", "TRIALING")).toEqual(ALL_MODULE_KEYS)
  })

  test("custom/unknown plan codes are platform-managed and keep all modules", () => {
    expect(effectiveModulesForPlan("CUSTOM_LEGACY", "ACTIVE")).toEqual(ALL_MODULE_KEYS)
  })

  test("missing plan code fails open to core only", () => {
    expect(effectiveModulesForPlan(null, "ACTIVE")).toEqual(["core"])
  })

  test("past-due and cancelled subscriptions lose paid modules", () => {
    expect(effectiveModulesForPlan("PROFESSIONAL", "PAST_DUE")).toEqual(["core"])
    expect(effectiveModulesForPlan("BUSINESS", "CANCELLED")).toEqual(["core"])
  })
})

describe("permission → module mapping", () => {
  test("payroll processing permissions require the payroll module", () => {
    expect(moduleForPermission("payroll:manage")).toBe("payroll")
    expect(moduleForPermission("payroll:approve")).toBe("payroll")
  })

  test("ESS payslip reading (payroll:read) is never plan-gated", () => {
    expect(moduleForPermission("payroll:read")).toBeNull()
  })

  test("talent modules map to their modules", () => {
    expect(moduleForPermission("recruitment:read")).toBe("recruitment")
    expect(moduleForPermission("recruitment:manage")).toBe("recruitment")
    expect(moduleForPermission("performance:read")).toBe("performance")
    expect(moduleForPermission("performance:manage")).toBe("performance")
  })

  test("reports and audit share the reports module", () => {
    expect(moduleForPermission("reports:read")).toBe("reports")
    expect(moduleForPermission("audit:read")).toBe("reports")
  })

  test("core permissions are ungated", () => {
    expect(moduleForPermission("employees:write")).toBeNull()
    expect(moduleForPermission("attendance:write")).toBeNull()
    expect(moduleForPermission("settings:manage")).toBeNull()
  })
})
