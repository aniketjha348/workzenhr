// ---------------------------------------------------------------------------
// #18 — the payslip tax breakup is a contract, not a JSON blob.
//
// The engine writes it, the PDF renderer and the statutory exports read it. These
// tests pin the shape, the tamper-proof reader, and the one behaviour that used
// to be wrong-but-plausible: reconstructing EPF for a legacy payslip with a
// hardcoded 15000 ceiling / 8.33% instead of the tenant's own rule.
// ---------------------------------------------------------------------------
import { describe, test, expect } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { computePayslip, readTaxBreakup, hasComputedEpf } from "@/lib/payroll-engine"
import { STATUTORY_FY2026_27 } from "@/lib/statutory-defaults"

const root = join(import.meta.dir, "..")
const read = (rel: string) => readFileSync(join(root, rel), "utf8")

const rules = Object.fromEntries(STATUTORY_FY2026_27.map((rule) => [rule.key, rule.config]))
const payslip = computePayslip(
  { grossMonthly: 50000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-11" },
  rules,
)

describe("TAXB-01 the chain writes what the readers expect", () => {
  test("an engine-computed breakup parses as reliable", () => {
    const parsed = readTaxBreakup(JSON.stringify(payslip.taxBreakup))
    expect(parsed.reliable).toBe(true)
    expect(parsed.breakup.EPF?.amount).toBe(payslip.taxBreakup.EPF.amount)
    expect(parsed.breakup.ESI?.applicable).toBe(payslip.taxBreakup.ESI.applicable)
    expect(parsed.breakup.TDS?.monthly).toBe(payslip.taxBreakup.TDS.monthly)
    expect(hasComputedEpf(parsed.breakup)).toBe(true)
  })

  test("rule version stamps survive the reader", () => {
    const raw = JSON.stringify({ ...payslip.taxBreakup, rules: { EPF: { version: 3, effectiveFrom: "2026-10-01" } }, lopDays: 0 })
    const parsed = readTaxBreakup(raw)
    expect(parsed.reliable).toBe(true)
    expect(parsed.breakup.rules?.EPF).toEqual({ version: 3, effectiveFrom: "2026-10-01" })
  })
})

describe("TAXB-02 a damaged row is never silently invented", () => {
  test("malformed JSON reports unreliable instead of throwing", () => {
    expect(readTaxBreakup("{not json").reliable).toBe(false)
    expect(readTaxBreakup("{not json").breakup).toEqual({})
  })

  test("a wrong shape is unreliable, not partially trusted", () => {
    const parsed = readTaxBreakup(JSON.stringify({ EPF: "nonsense", TDS: 42 }))
    expect(parsed.reliable).toBe(false)
  })

  test("an empty or null column is unreliable", () => {
    expect(readTaxBreakup(null).reliable).toBe(false)
    expect(readTaxBreakup("").reliable).toBe(false)
  })

  test("a legacy row without an EPF split is detectable", () => {
    const parsed = readTaxBreakup(JSON.stringify({ grossEarned: 50000 }))
    expect(parsed.reliable).toBe(true)
    expect(hasComputedEpf(parsed.breakup)).toBe(false)
  })
})

describe("TAXB-03 both readers use the shared contract", () => {
  test("the PDF renderer no longer parses JSON itself", () => {
    const pdf = read("src/lib/server/payslip-pdf.ts")
    expect(pdf).toContain("readTaxBreakup")
    expect(pdf).not.toContain("JSON.parse(payslip.taxBreakup)")
  })

  test("the statutory export uses the contract and the tenant's EPF rule", () => {
    const route = read("src/app/api/v1/tenant/payroll/runs/[id]/export/route.ts")
    expect(route).toContain("readTaxBreakup(slip.taxBreakup)")
    expect(route).toContain("pickEffectiveRules")
    // The old fallback hardcoded both the ceiling and the EPS rate.
    expect(route).not.toContain("epfWages = Math.min(round(basic), 15000)")
    expect(route).not.toContain("eps = round((epfWages * 8.33) / 100)")
  })

  test("reconstructed rows are disclosed in the file, not hidden", () => {
    const route = read("src/app/api/v1/tenant/payroll/runs/[id]/export/route.ts")
    expect(route).toContain("reconstructedRows")
    expect(route).toContain("reconstructed from legacy payslips")
  })
})

describe("TAXB-04 the EPF fallback honours the tenant ceiling", () => {
  test("a raised EPS ceiling changes the reconstructed EPS", () => {
    // Same basic wage, two tenants with different EPS ceilings.
    const basic = 25000
    const legacy = (epsCeiling: number, epsRate: number) => Math.round((Math.min(basic, epsCeiling) * epsRate) / 100)
    expect(legacy(15000, 8.33)).toBe(1250)
    expect(legacy(25000, 8.33)).toBe(2083)
    // The export route computes exactly this from epfCfg.epsCeiling / epsRate.
    const route = read("src/app/api/v1/tenant/payroll/runs/[id]/export/route.ts")
    expect(route).toContain("Math.min(epfWages, epsCeiling)")
    expect(route).toContain("Number(epfCfg.epsRate) || 8.33")
  })
})
