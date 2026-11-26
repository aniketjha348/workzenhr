import { describe, expect, test } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { computeCarryForward, leaveAvailable, leaveYearFor } from "../src/lib/leave-year"

const root = join(import.meta.dir, "..", "..", "..")
const read = (path: string) => readFileSync(join(root, "apps/web", path), "utf8")

describe("LEAVE-BALANCE-01 write path: adjustments and carry-forward", () => {
  test("leaveAvailable = entitled + carriedOver + adjustment − used", () => {
    expect(leaveAvailable({ entitled: 20, used: 5, carriedOver: 3, adjustment: 0 })).toBe(18)
    expect(leaveAvailable({ entitled: 20, used: 5, carriedOver: 0, adjustment: -3 })).toBe(12)
    expect(leaveAvailable({ entitled: 0, used: 0, carriedOver: 0, adjustment: 0 })).toBe(0)
  })

  test("carry-forward clamps to the cap and never carries debt", () => {
    expect(computeCarryForward({ entitled: 20, used: 5, carriedOver: 0, adjustment: 0 }, 0)).toBe(0) // cap 0 = none
    expect(computeCarryForward({ entitled: 20, used: 5, carriedOver: 0, adjustment: 0 }, 8)).toBe(8) // capped
    expect(computeCarryForward({ entitled: 20, used: 15, carriedOver: 0, adjustment: 0 }, 15)).toBe(5) // uncapped remainder
    expect(computeCarryForward({ entitled: 12, used: 15, carriedOver: 0, adjustment: 0 }, 6)).toBe(0) // overdrawn carries nothing
    expect(computeCarryForward({ entitled: 20, used: 5, carriedOver: 4, adjustment: -2 }, 30)).toBe(17)
  })

  test("carry-forward recomputes from the previous row, so it is idempotent", () => {
    const prev = { entitled: 20, used: 5, carriedOver: 8, adjustment: 0 }
    const first = computeCarryForward(prev, 10)
    // running it again reads the same previous-year row → same result
    expect(computeCarryForward(prev, 10)).toBe(first)
    expect(first).toBe(10)
  })

  test("balance rows expose adjustment and leave types expose carryForwardCap", () => {
    const schema = read("prisma/schema.prisma")
    expect(schema).toMatch(/model LeaveBalance[\s\S]*?adjustment\s+Float/)
    expect(schema).toMatch(/model LeaveType[\s\S]*?carryForwardCap\s+Float/)
    const migration = read("prisma/migrations/6_leave_balance_adjustments/migration.sql")
    expect(migration).toContain("adjustment")
    expect(migration).toContain("carry_forward_cap")
  })

  test("the write routes are HR-only and audited", () => {
    const carry = read("src/app/api/v1/tenant/leave-balances/carry-forward/route.ts")
    const adjust = read("src/app/api/v1/tenant/leave-balances/adjust/route.ts")
    for (const src of [carry, adjust]) {
      expect(src).toContain('requireTenant(req, "leave:manage")')
      expect(src).toContain("LEAVE_ADMIN_ROLES.has(ctx.user.role)")
      expect(src).toContain("auditTenant")
    }
    expect(adjust).toContain("reason")
  })

  test("leave request eligibility now counts adjustments", () => {
    const create = read("src/app/api/v1/tenant/leave-requests/route.ts")
    const decide = read("src/app/api/v1/tenant/leave-requests/[id]/route.ts")
    expect(create).toContain("(balance.adjustment || 0)")
    expect(decide).toContain("(balance.adjustment || 0)")
  })
})
