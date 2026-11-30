import { describe, expect, test } from "bun:test"
import {
  buildPayrollSnapshot,
  parseSnapshot,
  serializeSnapshot,
  snapshotHash,
} from "../src/lib/server/payroll-revisions"
import { compareRevisions } from "../src/lib/server/payroll-revision-service"

const base = () => buildPayrollSnapshot({
  period: "2026-11",
  employeeCount: 2,
  totalGross: 100000,
  totalDeductions: 20000,
  totalNet: 80000,
  ruleStamps: { pf: "v1", tax: "fy2026-27" },
  payslips: [
    { employeeId: "e1", gross: 60000, totalEarnings: 60000, totalDeductions: 12000, netPay: 48000, earnings: '[{"name":"Basic","amount":30000}]', deductions: '[{"name":"EPF","amount":7200}]', taxBreakup: '{"tds":2000}', structureId: "s1", employee: { employeeCode: "EMP001" } },
    { employeeId: "e2", gross: 40000, totalEarnings: 40000, totalDeductions: 8000, netPay: 32000, earnings: '[{"name":"Basic","amount":20000}]', deductions: '[{"name":"EPF","amount":4800}]', taxBreakup: '{"tds":1000}', structureId: "s1", employee: { employeeCode: "EMP002" } },
  ],
})

describe("payroll revision snapshots", () => {
  test("snapshot round-trips through JSON", () => {
    const s = base()
    expect(parseSnapshot(serializeSnapshot(s))).toEqual(s)
  })

  test("hash is deterministic and changes when a value changes", () => {
    const a = base()
    expect(snapshotHash(a)).toBe(snapshotHash(base()))
    const changed = base()
    changed.rows[0].netPay = 47000
    expect(snapshotHash(changed)).not.toBe(snapshotHash(a))
  })

  test("comparison reports employee-level deltas and totals", () => {
    const before = base()
    const after = base()
    after.rows[1].netPay = 33000
    after.totals.net = 81000
    const diff = compareRevisions(before, after)
    expect(diff.changes).toEqual([{ employeeId: "e2", field: "netPay", from: 32000, to: 33000 }])
    expect(diff.totalsFrom.net).toBe(80000)
    expect(diff.totalsTo.net).toBe(81000)
  })

  test("comparison detects added and removed rows", () => {
    const before = base()
    const after = base()
    after.rows.pop()
    const diff = compareRevisions(before, after)
    expect(diff.changes.some((c) => c.employeeId === "e2" && c.to === null)).toBe(true)
  })
})
