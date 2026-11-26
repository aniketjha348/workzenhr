// ---------------------------------------------------------------------------
// Money + attendance integrity rules introduced by the P1 audit batch:
// a required payroll period, a clamped custom-earnings block, one LOP rule, and
// document visibility that survives a search.
// ---------------------------------------------------------------------------
import { describe, test, expect } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { computePayslip } from "@/lib/payroll-engine"
import { deriveLopDays } from "@/lib/payroll-engine/lop"
import { STATUTORY_FY2026_27 } from "@/lib/statutory-defaults"

const root = join(import.meta.dir, "..")
const read = (rel: string) => readFileSync(join(root, rel), "utf8")
const rules = Object.fromEntries(STATUTORY_FY2026_27.map((rule) => [rule.key, rule.config]))

describe("MONEY-01 the payroll period is required", () => {
  test("computing without a period fails instead of paying a full month", () => {
    expect(() =>
      computePayslip({ grossMonthly: 30000, basicPercent: 50, hraPercent: 20, components: [], lopDays: 4 }, rules),
    ).toThrow(/period is required/i)
  })

  test("with a period, LOP proration applies", () => {
    const feb = computePayslip({ grossMonthly: 30000, basicPercent: 50, hraPercent: 20, components: [], lopDays: 4, period: "2026-02" }, rules)
    expect(feb.gross).toBeLessThan(30000)
  })
})

describe("MONEY-02 custom earnings can never exceed gross", () => {
  test("an oversized component block is clamped so earnings balance to gross", () => {
    const r = computePayslip(
      {
        grossMonthly: 30000, basicPercent: 50, hraPercent: 20, period: "2026-11",
        components: [{ name: "Oversized Bonus", amount: 90000, type: "EARNING" }],
      },
      rules,
    )
    const earned = r.earnings.reduce((sum, line) => sum + line.amount, 0)
    expect(earned).toBe(r.gross)
    expect(r.totalEarnings).toBe(r.gross)
  })
})

describe("MONEY-03 one LOP derivation", () => {
  test("status drives the default", () => {
    expect(deriveLopDays({ status: "ABSENT" })).toBe(1)
    expect(deriveLopDays({ status: "HALF_DAY" })).toBe(0.5)
    expect(deriveLopDays({ status: "PRESENT" })).toBe(0)
  })

  test("an approved (paid) half-day is not LOP", () => {
    expect(deriveLopDays({ status: "HALF_DAY", note: "Approved leave: sick" })).toBe(0)
  })

  test("an explicit value wins", () => {
    expect(deriveLopDays({ status: "PRESENT", lopDays: 1 })).toBe(1)
    expect(deriveLopDays({ status: "HALF_DAY", lopDays: 0.5 })).toBe(0.5)
  })

  test("every attendance write path uses it", () => {
    for (const file of [
      "src/app/api/v1/tenant/attendance/[id]/route.ts",
      "src/app/api/v1/tenant/attendance/route.ts",
      "src/app/api/v1/tenant/attendance/corrections/[id]/route.ts",
      "src/lib/server/payroll-run.ts",
    ]) {
      expect(read(file)).toContain("deriveLopDays")
    }
    // the single-record correction must actually persist the consequence
    expect(read("src/app/api/v1/tenant/attendance/[id]/route.ts")).toContain("lopDays,")
  })
})

describe("MONEY-04 structure validation uses the tenant's allowances", () => {
  test("no hardcoded fixed-allowance total in the writer", () => {
    const structures = read("src/app/api/v1/tenant/payroll/structures/route.ts")
    expect(structures).not.toContain("+ 2850 +")
    expect(structures).toContain("tenantPayslipAllowances")
  })

  test("computation and validation share one source", () => {
    const run = read("src/lib/server/payroll-run.ts")
    expect(run).toContain("export async function tenantPayslipAllowances")
    expect(run.split("tenantPayslipAllowances(tid)").length - 1).toBe(1)
  })
})

describe("MONEY-05 visibility survives a document search", () => {
  test("the search OR is AND-ed with the access predicate", () => {
    const docs = read("src/app/api/v1/tenant/documents/route.ts")
    expect(docs).toContain("AND: [")
    expect(docs).toContain("...(searchOR ? [{ OR: searchOR }] : [])")
    // the old spread form silently replaced the access OR
    expect(docs).not.toContain("...visibility,\n    ...(category")
  })
})

describe("MONEY-06 token and host rules fail closed", () => {
  test("an unparseable request URL is rejected, not skipped", () => {
    const api = read("src/lib/server/api.ts")
    expect(api).toContain('"Malformed request URL"')
    expect(api).not.toContain("} catch (e) {\n    if (e instanceof ApiError) throw e\n  }")
  })

  test("session introspection mirrors the guard host rules", () => {
    const session = read("src/app/api/v1/auth/session/route.ts")
    // admin host: platform sessions only
    expect(session).toContain('host.kind === "admin"')
    // off-host tenant session: redirect hint only, no permissions/plan payload
    expect(session).toContain('surface: "tenant-redirect"')
    const redirectBlock = session.slice(session.indexOf('surface: "tenant-redirect"') - 400)
    expect(redirectBlock.slice(0, 600)).not.toContain("permissions:")
  })
})

describe("MONEY-07 client failures do not hide or misroute data", () => {
  test("a session outage shows a retry state instead of a logout", () => {
    const store = read("src/components/hrms/app-root/session.ts")
    expect(store).toContain("error: message")
    expect(store).toContain("set({ session: null, loading: false, error: message })")
    const root = read("src/components/hrms/app-root.tsx")
    expect(root).toContain("sessionError")
    expect(root).toContain("You have not been signed out")
  })

  test("the mobile leave form only sends a real leave type id", () => {
    const mobile = readFileSync(join(root, "..", "mobile/src/screens/LeavesScreen.tsx"), "utf8")
    expect(mobile).not.toContain("res.balances[0].leaveTypeId || res.balances[0].leaveType?.id || res.balances[0].id")
    expect(read("src/app/api/v1/tenant/ess/route.ts")).toContain("leaveType: { select: { id: true, name: true, code: true } }")
  })

  test("the employee export goes through the host-aware helper", () => {
    const employees = read("src/components/hrms/tenant-employees.tsx")
    expect(employees).toContain("downloadViaApi(\"/api/v1/tenant/employees/export\"")
    expect(employees).not.toContain('window.open("/api/v1/tenant/employees/export"')
  })
})
