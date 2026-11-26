// ---------------------------------------------------------------------------
// The selected P2 batch: one grace constant, tenant-local report dates, a
// validated JSON reader, a lock that fails closed and a worker that will not
// fight an inline fill.
// ---------------------------------------------------------------------------
import { describe, test, expect } from "bun:test"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { readJsonWith } from "@/lib/server/json"
import { z } from "zod"

const root = join(import.meta.dir, "..")
const read = (rel: string) => readFileSync(join(root, rel), "utf8")

describe("P2-01 one past-due grace constant", () => {
  test("api.ts imports it instead of hardcoding 30 days", () => {
    const api = read("src/lib/server/api.ts")
    expect(api).toContain("PAST_DUE_GRACE_DAYS")
    expect(api).not.toContain("+ 30 * 86_400_000")
  })
})

describe("P2-02 report windows use the workspace calendar", () => {
  test("no server-UTC date arithmetic in reports", () => {
    const reports = read("src/lib/server/reports.ts")
    expect(reports).not.toContain("new Date(Date.now() - 30 * 86400000).toISOString().slice(0, 10)")
    expect(reports).toContain("addDaysISO(today, -30)")
    expect(reports).toContain("addDaysISO(today, -i)")
  })
})

describe("P2-03 readJsonWith validates instead of trusting", () => {
  const schema = z.object({ trialDays: z.number() })

  test("a valid document is returned", () => {
    expect(readJsonWith(JSON.stringify({ trialDays: 14 }), schema, { trialDays: 0 })).toEqual({ trialDays: 14 })
  })

  test("malformed or mismatched documents fall back", () => {
    expect(readJsonWith("not json", schema, { trialDays: 7 })).toEqual({ trialDays: 7 })
    expect(readJsonWith(JSON.stringify({ trialDays: "14" }), schema, { trialDays: 7 })).toEqual({ trialDays: 7 })
    expect(readJsonWith(null, schema, { trialDays: 7 })).toEqual({ trialDays: 7 })
  })
})

describe("P2-04 the distributed lock fails closed", () => {
  test("a broken Redis never grants the lock", () => {
    const redis = read("src/lib/server/redis.ts")
    expect(redis).toContain("Lock ${lockKey} unavailable")
    // the old fail-open branch returned a token on error
    expect(redis).not.toContain("// If redis is down, fallback to allowed")
  })
})

describe("P2-05 the consumer does not fight an inline fill", () => {
  test("a lost claim is treated as a skip, not a retry", () => {
    const queue = read("src/lib/server/queue.ts")
    expect(queue).toContain('=== "RUN_NOT_FILLABLE"')
    expect(queue).toContain("skipped: true as const")
  })
})

describe("P2-06 queue failures are visible to the caller", () => {
  test("a duplicate period is a 409 on the async path too", () => {
    const route = read("src/app/api/v1/tenant/payroll/runs/route.ts")
    expect(route).toContain('"DUPLICATE_RUN"')
    expect(route).toContain('.code === "P2002"')
  })

  test("the worker marks a terminally failed run instead of leaving an empty draft", () => {
    const queue = read("src/lib/server/queue.ts")
    expect(queue).toContain('status: "CANCELLED"')
    expect(queue).toContain("Worker failed:")
    expect(queue).toContain("finalAttempt")
  })
})

describe("P2-07 the platform plane is documented as RLS-exempt", () => {
  test("startup warns when one role serves both planes", () => {
    expect(read("src/lib/db.ts")).toContain("needs a BYPASSRLS role")
  })

  test("the provisioning doc exists", () => {
    const doc = readFileSync(join(root, "..", "..", "doc", "POSTGRES_RLS.md"), "utf8")
    expect(doc).toContain("BYPASSRLS")
    expect(doc).toContain("runWithTenantContext")
  })
})
