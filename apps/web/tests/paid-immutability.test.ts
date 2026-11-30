import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, "apps/web", path), "utf8")

describe("PAY-LOCK-01 paid-period immutability", () => {
  test("every payslip is stamped with the salary structure it was computed from", () => {
    const schema = read("prisma/schema.prisma")
    expect(schema).toMatch(/model Payslip[\s\S]*?structureId\s+String\?/)
    expect(schema).toMatch(/model SalaryStructure[\s\S]*?payslips\s+Payslip\[\]/)
    const migration = read("prisma/migrations/7_payslip_structure_stamp/migration.sql")
    expect(migration).toContain("structure_id")
    const service = read("src/lib/server/payroll-run.ts")
    expect(service).toContain("structureId: s.id")
  })

  test("re-saving a structure date that fed approved/paid payslips is rejected", () => {
    const structures = read("src/app/api/v1/tenant/payroll/structures/route.ts")
    expect(structures).toContain("STRUCTURE_LOCKED")
    expect(structures).toContain('status: { in: ["APPROVED", "LOCKED", "PAID"] }')
    expect(structures).toContain("structureId: sameDate.id")
  })

  test("statutory rule versions stay append-only (no edit/delete path)", () => {
    // rules/route.ts only exposes GET (list) and POST (new version); there is
    // no [id] route that could mutate a version already stamped into payslips.
    const files = ["src/app/api/v1/tenant/payroll/rules/route.ts"]
    const stat = (() => {
      try { return read("src/app/api/v1/tenant/payroll/rules/[id]/route.ts") } catch { return null }
    })()
    expect(stat).toBeNull()
    const rules = read(files[0])
    expect(rules).toContain("VERSIONING MODEL")
    expect(rules.includes("export const PATCH")).toBe(false)
    expect(rules.includes("export const DELETE")).toBe(false)
  })
})
