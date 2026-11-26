import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import {
  MODULES,
  PLANS,
  planByCode,
  effectiveModulesForPlan,
  parsePlanModules,
  moduleForPermission,
  ALL_MODULE_KEYS,
  TRIAL_DAYS,
} from "../src/lib/plans"

const readSrc = (rel: string) => readFileSync(join(import.meta.dir, "..", "src", rel), "utf8")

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

  test("custom/unknown plan codes are fail-safe: declared bundle or core-only", () => {
    // was the entitlement hole: unknown codes silently unlocked every module
    expect(effectiveModulesForPlan("CUSTOM_LEGACY", "ACTIVE")).toEqual(["core"])
    expect(effectiveModulesForPlan("CUSTOM_LEGACY", "ACTIVE", JSON.stringify(["payroll"]))).toEqual(["core", "payroll"])
  })

  test("missing plan code fails open to core only", () => {
    expect(effectiveModulesForPlan(null, "ACTIVE")).toEqual(["core"])
  })

  test("past-due and cancelled subscriptions lose paid modules", () => {
    expect(effectiveModulesForPlan("PROFESSIONAL", "PAST_DUE")).toEqual(["core"])
    expect(effectiveModulesForPlan("BUSINESS", "CANCELLED")).toEqual(["core"])
  })
})

describe("custom plan module bundles (SEC-PLAN-01)", () => {
  test("an unknown plan code no longer unlocks every module", () => {
    // was the entitlement hole: arbitrary codes got ALL_MODULE_KEYS
    expect(effectiveModulesForPlan("ENTERPRISE-XXL")).toEqual(["core"])
    expect(effectiveModulesForPlan("ENTERPRISE-XXL", "ACTIVE")).toEqual(["core"])
  })

  test("a custom plan uses exactly the modules declared on its row, core always included", () => {
    expect(effectiveModulesForPlan("CUSTOM_DEAL", "ACTIVE", JSON.stringify(["payroll", "reports"]))).toEqual(["core", "payroll", "reports"])
    // duplicate and unknown keys are dropped, core is never lost
    expect(parsePlanModules(JSON.stringify(["payroll", "payroll", "sso", "vaporware"]))).toEqual(["core", "payroll"])
  })

  test("missing, malformed or empty stored bundles fail safe to core-only", () => {
    expect(parsePlanModules(undefined)).toEqual(["core"])
    expect(parsePlanModules(null)).toEqual(["core"])
    expect(parsePlanModules("not json")).toEqual(["core"])
    expect(parsePlanModules("[]")).toEqual(["core"])
    expect(parsePlanModules(JSON.stringify([]))).toEqual(["core"])
    expect(effectiveModulesForPlan("CUSTOM_DEAL", "ACTIVE", "not json")).toEqual(["core"])
  })

  test("known catalog codes still resolve to their exact bundle", () => {
    expect(effectiveModulesForPlan("STARTER", "ACTIVE")).toEqual(["core"])
    expect(effectiveModulesForPlan("PROFESSIONAL", "ACTIVE")).toContain("payroll")
    expect(effectiveModulesForPlan("PROFESSIONAL", "ACTIVE")).not.toContain("recruitment")
  })

  test("platform plans CRUD validates module keys", () => {
    const create = readSrc("app/api/v1/platform/plans/route.ts")
    const patch = readSrc("app/api/v1/platform/plans/[id]/route.ts")
    for (const src of [create, patch]) {
      expect(src).toContain("ALL_MODULE_KEYS.includes(k)")
      expect(src).toContain("parsePlanModules")
    }
  })
})

describe("permission → module mapping", () => {
  test("payroll processing permissions require the payroll module", () => {
    expect(moduleForPermission("payroll:manage")).toBe("payroll")
    expect(moduleForPermission("payroll:approve")).toBe("payroll")
  })

  test("org-wide payroll read is plan-gated, self-service is not", () => {
    // Splitting the two is what stops a free-plan owner from reading and
    // exporting the whole organisation's payroll.
    expect(moduleForPermission("payroll:read")).toBe("payroll")
    expect(moduleForPermission("payroll:self:read")).toBeNull()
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
