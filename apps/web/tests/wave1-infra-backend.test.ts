import { afterEach, beforeEach, describe, expect, mock, setSystemTime, test } from "bun:test"
import { EventEmitter } from "node:events"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { computePayslip } from "../src/lib/payroll-engine"
import { STATUTORY_FY2026_27 } from "../src/lib/statutory-defaults"
import type { StatutoryConfigs } from "../src/lib/payroll-engine/components"
import { hashPassword } from "../src/lib/server/passwords"
import { hashToken } from "../src/lib/server/tokens"
import { deleteDocument, putDocument } from "../src/lib/server/storage"

// ---------- Controlled Redis & DB mocks (must be declared before route imports) ----------
const redisState = {
  readyOnConnect: true,
  failEval: false,
  kv: new Map<string, string>(),
  counters: new Map<string, number>(),
  deletedKeys: [] as string[],
}

class MockRedis extends EventEmitter {
  status = "wait"
  constructor() {
    super()
  }
  async connect() {
    this.status = "connecting"
    if (redisState.readyOnConnect) {
      setTimeout(() => {
        this.status = "ready"
        this.emit("connect")
        this.emit("ready")
      }, 10)
    } else {
      setTimeout(() => {
        this.status = "close"
        this.emit("error", new Error("ECONNREFUSED"))
        this.emit("close")
      }, 5)
    }
  }
  async ping() {
    if (this.status !== "ready") throw new Error("Not ready")
    return "PONG"
  }
  async eval(_script: string, _numKeys: number, key: string, _limit: string, windowSeconds: string) {
    if (redisState.failEval || this.status !== "ready") throw new Error("Redis failure")
    const next = (redisState.counters.get(key) || 0) + 1
    redisState.counters.set(key, next)
    return [next, Number(windowSeconds)]
  }
  async get(key: string) {
    return redisState.kv.get(key) ?? null
  }
  async setex(key: string, _ttl: number, value: string) {
    redisState.kv.set(key, value)
    return "OK"
  }
  async del(key: string) {
    redisState.deletedKeys.push(key)
    redisState.kv.delete(key)
    redisState.counters.delete(key)
    return 1
  }
  scanStream() {
    const stream = new EventEmitter()
    setTimeout(() => stream.emit("end"), 0)
    return stream
  }
}

let mockRedisSingleton: MockRedis | null = null
mock.module("ioredis", () => ({
  default: class extends MockRedis {
    constructor() {
      super()
      // eslint-disable-next-line @typescript-eslint/no-this-alias
      mockRedisSingleton = this
    }
  },
}))

type MockSessionState = {
  kind: "TENANT" | "PLATFORM"
  role: string
  employeeId?: string | null
  tenantStatus?: string
  planCode?: string
  subStatus?: string
}

const dbState = {
  session: {
    kind: "TENANT",
    role: "OWNER",
    employeeId: "emp_1",
    tenantStatus: "ACTIVE",
    planCode: "PROFESSIONAL",
    subStatus: "ACTIVE",
  } as MockSessionState,
  tenants: [] as Array<Record<string, unknown>>,
  tenantUsers: [] as Array<Record<string, unknown>>,
  platformUsers: [] as Array<Record<string, unknown>>,
  plans: [] as Array<Record<string, unknown>>,
  subscriptions: [] as Array<Record<string, unknown>>,
  employees: [] as Array<Record<string, unknown>>,
  departments: [] as Array<Record<string, unknown>>,
  designations: [] as Array<Record<string, unknown>>,
  payrollRuns: [] as Array<Record<string, unknown>>,
  payrollRevisions: [] as Array<Record<string, unknown>>,
  payslips: [] as Array<Record<string, unknown>>,
  documents: [] as Array<Record<string, unknown>>,
  attendanceRecords: [] as Array<Record<string, unknown>>,
  payments: [] as Array<Record<string, unknown>>,
  passwordResetTokens: [] as Array<Record<string, unknown>>,
  captured: {
    attendanceGte: [] as string[],
    designationUpdated: [] as Array<Record<string, unknown>>,
    payrollRunUpdated: [] as Array<Record<string, unknown>>,
    resetTokensCreated: 0,
    tenantCreatedSettings: null as Record<string, unknown> | null,
  },
}

const baseMockDb = {
  $queryRaw: async () => [{ 1: 1 }],
  $transaction: async (fnOrOps: unknown) => {
    if (typeof fnOrOps === "function") return fnOrOps(baseMockDb)
    if (Array.isArray(fnOrOps)) return Promise.all(fnOrOps)
    return null
  },
  authSession: {
    findUnique: async () => {
      if (dbState.session.kind === "PLATFORM") {
        return {
          id: "sess_1",
          kind: "PLATFORM",
          platformUserId: "pu_1",
          tenantUserId: null,
          expiresAt: new Date(Date.now() + 60_000),
        }
      }
      return {
        id: "sess_1",
        kind: "TENANT",
        platformUserId: null,
        tenantUserId: "tu_1",
        expiresAt: new Date(Date.now() + 60_000),
      }
    },
    create: async () => ({ id: "sess_new" }),
    deleteMany: async () => ({ count: 1 }),
    count: async () => 1,
  },
  platformUser: {
    findUnique: async (args: { where: { id?: string; email?: string } }) => {
      if (args.where.email) {
        return dbState.platformUsers.find((u) => u.email === args.where.email) ?? null
      }
      return {
        id: "pu_1",
        email: "admin@workzenhr.in",
        name: "Platform Admin",
        role: dbState.session.role,
        status: "ACTIVE",
      }
    },
    update: async () => ({}),
  },
  tenantUser: {
    findUnique: async () => ({
      id: "tu_1",
      email: "user@acme.com",
      name: "Acme User",
      role: dbState.session.role,
      status: "ACTIVE",
      employeeId: dbState.session.employeeId ?? "emp_1",
      tenant: {
        id: "ten_1",
        slug: "acme",
        name: "Acme",
        status: dbState.session.tenantStatus ?? "ACTIVE",
        timezone: "Asia/Kolkata",
        branding: "{}",
      },
    }),
    findFirst: async (args: { where: Record<string, unknown> }) => {
      return dbState.tenantUsers.find((u) => {
        if (args.where.inviteTokenHash && u.inviteTokenHash !== args.where.inviteTokenHash) return false
        if (args.where.status && u.status !== args.where.status) return false
        return true
      }) ?? null
    },
    findMany: async (args: { where: Record<string, unknown> }) => {
      return dbState.tenantUsers.filter((u) => {
        if (args.where.email && u.email !== args.where.email) return false
        if (args.where.tenantId && u.tenantId !== args.where.tenantId) return false
        return true
      })
    },
    create: async () => ({ id: "tu_created" }),
    update: async () => ({}),
    updateMany: async () => ({ count: 1 }),
  },
  tenant: {
    findUnique: async (args: { where: { id?: string; slug?: string } }) => {
      return dbState.tenants.find((t) => (args.where.id ? t.id === args.where.id : t.slug === args.where.slug)) ?? null
    },
    findFirst: async (args: { where: Record<string, unknown> }) => {
      return dbState.tenants.find((t) => {
        if (args.where.slug && t.slug !== args.where.slug) return false
        if ("deletedAt" in args.where && t.deletedAt !== args.where.deletedAt) return false
        return true
      }) ?? null
    },
    findMany: async (args?: { where?: Record<string, unknown> }) => {
      return dbState.tenants.filter((t) => {
        if (args?.where && "deletedAt" in args.where && t.deletedAt !== args.where.deletedAt) return false
        return true
      })
    },
    count: async () => dbState.tenants.length,
    create: async (args: { data: Record<string, unknown> }) => {
      dbState.captured.tenantCreatedSettings = JSON.parse(String(args.data.settings || "{}"))
      return { id: String(args.data.id || "ten_new"), slug: String(args.data.slug), status: String(args.data.status || "TRIALING") }
    },
  },
  plan: {
    findUnique: async (args: { where: { code?: string; id?: string } }) => {
      return dbState.plans.find((p) => (args.where.code ? p.code === args.where.code : p.id === args.where.id)) ?? null
    },
    findMany: async () => dbState.plans,
  },
  subscription: {
    findFirst: async () => ({
      id: "sub_1",
      tenantId: "ten_1",
      status: dbState.session.subStatus ?? "ACTIVE",
      trialEndsAt: null,
      renewsAt: new Date(Date.now() + 86400_000 * 20),
      pastDueSince: null,
      cancelledAt: null,
      plan: { code: dbState.session.planCode ?? "PROFESSIONAL" },
    }),
    findMany: async () => dbState.subscriptions,
    create: async () => ({ id: "sub_new" }),
  },
  tenantSetting: {
    findUnique: async () => ({ id: "ts_1", tenantId: "ten_1", data: JSON.stringify({ fiscalYearStart: "APRIL" }) }),
    create: async () => ({}),
  },
  employee: {
    findFirst: async () => dbState.employees[0] ?? null,
    findMany: async () => dbState.employees,
    groupBy: async () => dbState.employees.map((e) => ({ tenantId: e.tenantId, _count: { _all: e.count ?? 1 } })),
  },
  department: {
    findFirst: async (args: { where: { id?: string; tenantId?: string } }) => {
      return dbState.departments.find((d) => d.id === args.where.id && d.tenantId === args.where.tenantId) ?? null
    },
  },
  designation: {
    findFirst: async (args: { where: { id?: string; tenantId?: string } }) => {
      return dbState.designations.find((d) => d.id === args.where.id && d.tenantId === args.where.tenantId) ?? null
    },
    update: async (args: { data: Record<string, unknown> }) => {
      dbState.captured.designationUpdated.push(args.data)
      return {}
    },
  },
  attendanceRecord: {
    findUnique: async () => null,
    findMany: async (args: { where?: { date?: { gte?: string } } }) => {
      if (args.where?.date?.gte) dbState.captured.attendanceGte.push(args.where.date.gte)
      return dbState.attendanceRecords
    },
    groupBy: async (args: { where?: { date?: { gte?: string } } }) => {
      if (args.where?.date?.gte) dbState.captured.attendanceGte.push(args.where.date.gte)
      return []
    },
  },
  leaveBalance: { findMany: async () => [] },
  leaveRequest: { findMany: async () => [] },
  leaveType: { create: async () => ({}) },
  shift: { create: async () => ({}) },
  // The export route reads the effective EPF rule so a legacy payslip fallback
  // reproduces the tenant ceiling instead of a hardcoded 15000.
  payrollRule: { create: async () => ({}), findMany: async () => [] },
  announcement: { create: async () => ({}), findMany: async () => [] },
  holiday: { findMany: async () => [] },
  goal: { findMany: async () => [] },
  performanceReview: { findMany: async () => [] },
  salaryStructure: { findFirst: async () => null },
  payrollRevision: {
    findFirst: async (args: { where: { id?: string; tenantId?: string; payrollRunId?: string; status?: string } }) =>
      dbState.payrollRevisions.find(
        (r) =>
          (!args.where.id || r.id === args.where.id) &&
          (!args.where.tenantId || r.tenantId === args.where.tenantId) &&
          (!args.where.payrollRunId || r.payrollRunId === args.where.payrollRunId) &&
          (!args.where.status || r.status === args.where.status),
      ) ?? null,
    updateMany: async () => ({ count: 1 }),
  },
  payrollRun: {
    findFirst: async (args: { where: { id?: string; tenantId?: string } }) => {
      return dbState.payrollRuns.find((r) => r.id === args.where.id && r.tenantId === args.where.tenantId) ?? null
    },
    updateMany: async (args: { data: Record<string, unknown> }) => {
      dbState.captured.payrollRunUpdated.push(args.data)
      return { count: 1 }
    },
  },
  payslip: {
    findFirst: async (args: { where: { id?: string; tenantId?: string } }) => {
      return dbState.payslips.find((p) => p.id === args.where.id && p.tenantId === args.where.tenantId) ?? null
    },
    findMany: async () => dbState.payslips,
    deleteMany: async () => ({ count: 0 }),
    count: async (args: { where?: { payrollRunId?: string; tenantId?: string } }) =>
      dbState.payslips.filter(
        (p) => (!args?.where?.payrollRunId || p.payrollRunId === args.where.payrollRunId)
          && (!args?.where?.tenantId || p.tenantId === args.where.tenantId),
      ).length,
  },
  documentFile: {
    findFirst: async (args: { where: { id?: string; tenantId?: string } }) => {
      return dbState.documents.find((d) => d.id === args.where.id && d.tenantId === args.where.tenantId) ?? null
    },
    findMany: async () => [],
  },
  notificationMsg: { createMany: async () => ({ count: 0 }) },
  tenantAuditLog: { create: async () => ({}) },
  platformAuditLog: {
    count: async () => 0,
    findMany: async () => [],
    create: async () => ({}),
  },
  payment: { findMany: async () => dbState.payments },
  passwordResetToken: {
    create: async () => {
      dbState.captured.resetTokensCreated++
      return {}
    },
    deleteMany: async () => ({ count: 0 }),
  },
}

mock.module("@/lib/db", () => ({
  db: baseMockDb,
  platformDb: baseMockDb,
}))

// Route & library imports after mocks
const { checkRateLimit } = await import("../src/lib/server/rate-limit")
const { loginTenantUser } = await import("../src/lib/server/auth")
const { isSlugAvailable, provisionTenant } = await import("../src/lib/server/provisioning")
const { GET: healthGet } = await import("../src/app/api/v1/platform/health/route")
const { POST: loginPost } = await import("../src/app/api/v1/auth/login/route")
const { POST: inviteAcceptPost } = await import("../src/app/api/v1/auth/invite/accept/route")
const { POST: signupPost } = await import("../src/app/api/v1/auth/signup/route")
const { POST: forgotPost } = await import("../src/app/api/v1/auth/forgot-password/route")
const { PATCH: designationPatch } = await import("../src/app/api/v1/tenant/designations/[id]/route")
const { GET: essGet } = await import("../src/app/api/v1/tenant/ess/route")
const { GET: employeeGet } = await import("../src/app/api/v1/tenant/employees/[id]/route")
const { GET: payrollExportGet } = await import("../src/app/api/v1/tenant/payroll/runs/[id]/export/route")
const { PATCH: payrollRunPatch } = await import("../src/app/api/v1/tenant/payroll/runs/[id]/route")
const { GET: payslipHtmlGet } = await import("../src/app/api/v1/tenant/payroll/payslips/[id]/route")
const { POST: platformTenantPost } = await import("../src/app/api/v1/platform/tenants/route")
const { GET: platformOverviewGet } = await import("../src/app/api/v1/platform/overview/route")
const { GET: documentDownloadGet } = await import("../src/app/api/v1/tenant/documents/[id]/route")

const root = join(import.meta.dir, "..", "..", "..")
const originalEnv = process.env.NODE_ENV

function authedReq(url: string, init: RequestInit = {}, host = "acme.localhost:3000"): Request {
  const headers = new Headers(init.headers)
  headers.set("host", host)
  headers.set("cookie", "mhr_session=test-session-token")
  if (init.body && !headers.has("content-type")) headers.set("content-type", "application/json")
  return new Request(url, { ...init, headers })
}

beforeEach(() => {
  redisState.readyOnConnect = true
  redisState.failEval = false
  redisState.kv.clear()
  redisState.counters.clear()
  redisState.deletedKeys = []
  if (mockRedisSingleton) {
    mockRedisSingleton.status = "ready"
  }
  dbState.session = { kind: "TENANT", role: "OWNER", employeeId: "emp_1", tenantStatus: "ACTIVE", planCode: "PROFESSIONAL", subStatus: "ACTIVE" }
  dbState.tenants = []
  dbState.tenantUsers = []
  dbState.platformUsers = []
  dbState.plans = []
  dbState.subscriptions = []
  dbState.employees = []
  dbState.departments = []
  dbState.designations = []
  dbState.payrollRuns = []
  dbState.payslips = []
  dbState.documents = []
  dbState.attendanceRecords = []
  dbState.payments = []
  dbState.captured = { attendanceGte: [], designationUpdated: [], payrollRunUpdated: [], resetTokensCreated: 0, tenantCreatedSettings: null }
})

afterEach(() => {
  setSystemTime()
  ;(process.env as Record<string, string | undefined>).NODE_ENV = originalEnv
})

describe("Wave 1 build & Redis readiness", () => {
  test("package.json copies static and public assets to monorepo standalone root when present", () => {
    const pkg = JSON.parse(readFileSync(join(root, "apps/web/package.json"), "utf8")) as { scripts: { build: string; start: string } }
    expect(pkg.scripts.build).toContain(".next/standalone/apps/web")
    expect(pkg.scripts.build).toContain(".next/static")
    expect(pkg.scripts.build).toContain("public")
    expect(pkg.scripts.start).toContain("node .next/standalone/apps/web/server.js")
  })

  test("cold-start rate limit awaits Redis readiness instead of returning 429, while genuine Redis outage fails closed in production", async () => {
    ;(process.env as Record<string, string | undefined>).NODE_ENV = "production"
    if (mockRedisSingleton) {
      mockRedisSingleton.status = "wait"
    }
    redisState.readyOnConnect = true
    const coldStartRes = await checkRateLimit("login:cold-start", 5, 300)
    expect(coldStartRes.success).toBe(true)
    expect(coldStartRes.remaining).toBe(4)

    // Simulate Redis unavailable in production -> MUST fail closed (no in-memory fallback)
    if (mockRedisSingleton) {
      mockRedisSingleton.status = "close"
    }
    redisState.failEval = true
    const outageRes = await checkRateLimit("login:outage", 5, 300)
    expect(outageRes.success).toBe(false)
    expect(outageRes.remaining).toBe(0)
  })

  test("platform health ?detail=1 exposes Redis readiness without exposing details on public liveness probe", async () => {
    const livenessRes = await healthGet(new Request("http://admin.localhost:3000/api/v1/platform/health"))
    expect(livenessRes.status).toBe(200)
    const livenessBody = await livenessRes.json()
    expect(livenessBody.health).toBeUndefined()

    dbState.session = { kind: "PLATFORM", role: "SUPER_ADMIN" }
    const detailRes = await healthGet(authedReq("http://admin.localhost:3000/api/v1/platform/health?detail=1", {}, "admin.localhost:3000"))
    expect(detailRes.status).toBe(200)
    const detailBody = await detailRes.json()
    expect(detailBody.metrics.redisReady).toBe(true)
    expect(detailBody.health.services.some((s: { name: string; status: string }) => s.name.includes("Redis") && s.status === "operational")).toBe(true)
  })
})

describe("Wave 1 auth, enumeration & slug caching fixes", () => {
  test("login masks SUSPENDED and INVITED on tenant/admin hosts and distinguishes INVITED internally", async () => {
    const password = "Password123"
    const passwordHash = hashPassword(password)
    dbState.tenants = [{ id: "ten_1", slug: "acme", name: "Acme", status: "ACTIVE", branding: "{}", deletedAt: null }]
    dbState.tenantUsers = [
      { id: "u_inv", tenantId: "ten_1", email: "inv@acme.com", name: "Inv", passwordHash, role: "EMPLOYEE", status: "INVITED", mustChangePassword: false, employeeId: null, tenant: dbState.tenants[0] },
      { id: "u_sus", tenantId: "ten_1", email: "sus@acme.com", name: "Sus", passwordHash, role: "EMPLOYEE", status: "SUSPENDED", mustChangePassword: false, employeeId: null, tenant: dbState.tenants[0] },
    ]

    const invInternal = await loginTenantUser("inv@acme.com", password, "acme")
    expect(invInternal.ok).toBe(false)
    expect(invInternal.reason).toBe("INVITED")

    const susRes = await loginPost(authedReq("http://acme.localhost:3000/api/v1/auth/login", {
      method: "POST",
      body: JSON.stringify({ email: "sus@acme.com", password }),
    }))
    expect(susRes.status).toBe(401)
    const susJson = await susRes.json()
    expect(susJson.error).toBe("Invalid email or password.")
    expect(susJson.code).toBe("INVALID")

    const invRes = await loginPost(authedReq("http://acme.localhost:3000/api/v1/auth/login", {
      method: "POST",
      body: JSON.stringify({ email: "inv@acme.com", password }),
    }))
    expect(invRes.status).toBe(401)
    expect((await invRes.json()).code).toBe("INVALID")
  })

  test("invite/accept enforces complexity, checks active/trialing tenant, and returns slug", async () => {
    const rawToken = "a".repeat(32)
    dbState.tenantUsers = [
      { id: "tu_inv", tenantId: "ten_1", email: "new@acme.com", role: "EMPLOYEE", status: "INVITED", inviteTokenHash: hashToken(rawToken), inviteTokenExpiresAt: new Date(Date.now() + 60_000), tenant: { slug: "acme", status: "SUSPENDED" } },
    ]

    const weakRes = await inviteAcceptPost(authedReq("http://localhost:3000/api/v1/auth/invite/accept", {
      method: "POST",
      body: JSON.stringify({ token: rawToken, newPassword: "onlyletters" }),
    }, "localhost:3000"))
    expect(weakRes.status).toBe(422)

    const suspendedRes = await inviteAcceptPost(authedReq("http://localhost:3000/api/v1/auth/invite/accept", {
      method: "POST",
      body: JSON.stringify({ token: rawToken, newPassword: "Password1" }),
    }, "localhost:3000"))
    expect(suspendedRes.status).toBe(403)
    expect((await suspendedRes.json()).code).toBe("WORKSPACE_INACTIVE")

    ;(dbState.tenantUsers[0].tenant as { status: string }).status = "ACTIVE"
    const okRes = await inviteAcceptPost(authedReq("http://localhost:3000/api/v1/auth/invite/accept", {
      method: "POST",
      body: JSON.stringify({ token: rawToken, newPassword: "Password1" }),
    }, "localhost:3000"))
    expect(okRes.status).toBe(200)
    expect((await okRes.json()).slug).toBe("acme")
  })

  test("signup enforces password complexity and max length", async () => {
    const weakRes = await signupPost(authedReq("http://localhost:3000/api/v1/auth/signup", {
      method: "POST",
      body: JSON.stringify({ orgName: "Beta Corp", slug: "beta", ownerName: "Sam", email: "sam@beta.com", password: "weakpassword", planCode: "STARTER" }),
    }, "localhost:3000"))
    expect(weakRes.status).toBe(422)

    const longRes = await signupPost(authedReq("http://localhost:3000/api/v1/auth/signup", {
      method: "POST",
      body: JSON.stringify({ orgName: "Beta Corp", slug: "beta", ownerName: "Sam", email: "sam@beta.com", password: "A1".repeat(65), planCode: "STARTER" }),
    }, "localhost:3000"))
    expect(longRes.status).toBe(422)
  })

  test("forgot-password returns uniform 200 on per-account cooldown instead of 429 enumeration", async () => {
    redisState.counters.set("rate:pwreset:acct:victim@acme.com", 3)
    const res = await forgotPost(authedReq("http://localhost:3000/api/v1/auth/forgot-password", {
      method: "POST",
      body: JSON.stringify({ email: "victim@acme.com" }),
    }, "localhost:3000"))
    expect(res.status).toBe(200)
    const body = await res.json()
    expect(body.ok).toBe(true)
    expect(dbState.captured.resetTokensCreated).toBe(0)
  })

  test("isSlugAvailable checks deletedAt: null and provisionTenant invalidates slug_lookup cache", async () => {
    dbState.tenants = [{ id: "ten_del", slug: "deleted-co", status: "DELETED", deletedAt: new Date() }]
    expect(await isSlugAvailable("Deleted-Co")).toBe(true)

    dbState.plans = [{ id: "plan_1", code: "STARTER", isActive: true, trialDays: 0 }]
    await provisionTenant({
      name: "Fresh Org",
      slug: "freshorg",
      ownerName: "Owner",
      ownerEmail: "owner@freshorg.com",
      password: "Password1",
      planCode: "STARTER",
    })
    expect(redisState.deletedKeys).toContain("slug_lookup:freshorg")
  })
})

describe("Wave 1 tenant isolation, timezone, payroll, documents & platform fixes", () => {
  test("designation PATCH rejects cross-tenant departmentId with 422", async () => {
    dbState.designations = [{ id: "des_1", tenantId: "ten_1", title: "Engineer", level: 2, departmentId: null }]
    dbState.departments = [{ id: "dept_other", tenantId: "ten_2", name: "Other" }]

    const res = await designationPatch(
      authedReq("http://acme.localhost:3000/api/v1/tenant/designations/des_1", {
        method: "PATCH",
        body: JSON.stringify({ departmentId: "dept_other" }),
      }),
      { params: Promise.resolve({ id: "des_1" }) },
    )
    expect(res.status).toBe(422)
    expect(dbState.captured.designationUpdated).toHaveLength(0)
  })

  test("ess and employee detail use tenant timezone for 30-day window and ess includes halfDay", async () => {
    setSystemTime(new Date("2026-01-31T19:00:00Z")) // 00:30 IST on 2026-02-01
    dbState.employees = [{ id: "emp_1", tenantId: "ten_1", firstName: "Aarav", lastName: "Mehta", emergencyContact: null, assets: null, department: null, designation: null, manager: null }]
    dbState.attendanceRecords = [
      { status: "PRESENT", date: "2026-02-01" },
      { status: "HALF_DAY", date: "2026-01-31" },
    ]

    const essRes = await essGet(authedReq("http://acme.localhost:3000/api/v1/tenant/ess"))
    expect(essRes.status).toBe(200)
    const essBody = await essRes.json()
    expect(dbState.captured.attendanceGte[0]).toBe("2026-01-02")
    expect(essBody.attendanceThisMonth.halfDay).toBe(1)

    await employeeGet(
      authedReq("http://acme.localhost:3000/api/v1/tenant/employees/emp_1"),
      { params: Promise.resolve({ id: "emp_1" }) },
    )
    expect(dbState.captured.attendanceGte).toEqual(["2026-01-02", "2026-02-01", "2026-01-02"])
  })

  test("payroll ECR and ESI exports honor stored taxBreakup and never attribute ESI to LOP employees above ceiling", async () => {
    const baseRules: StatutoryConfigs = Object.fromEntries(STATUTORY_FY2026_27.map((r) => [r.key, r.config]))
    const highGrossLop = computePayslip({ grossMonthly: 25000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-11", lopDays: 10 }, baseRules)
    const esiEligibleLop = computePayslip({ grossMonthly: 21000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-11", lopDays: 10 }, baseRules)
    const customEpf = computePayslip(
      { grossMonthly: 50000, basicPercent: 50, hraPercent: 20, components: [], period: "2026-11" },
      { ...baseRules, EPF: { ...baseRules.EPF, wageCeiling: 20000, employeeRate: 10, employerRate: 10, epsRate: 8.33 } },
    )

    dbState.payrollRuns = [{ id: "run_1", tenantId: "ten_1", period: "2026-11", status: "APPROVED" }]
    dbState.payslips = [
      {
        id: "ps_high", gross: highGrossLop.gross, netPay: highGrossLop.netPay, totalEarnings: highGrossLop.totalEarnings, totalDeductions: highGrossLop.totalDeductions,
        earnings: JSON.stringify(highGrossLop.earnings), deductions: JSON.stringify(highGrossLop.deductions), taxBreakup: JSON.stringify(highGrossLop.taxBreakup),
        employee: { employeeCode: "EMP001", firstName: "Rohan", lastName: "Shah", uan: "1001", esiNumber: "", bankAccountNumber: "", bankIfsc: "", bankName: "", pan: "", taxRegime: "NEW" },
      },
      {
        id: "ps_esi", gross: esiEligibleLop.gross, netPay: esiEligibleLop.netPay, totalEarnings: esiEligibleLop.totalEarnings, totalDeductions: esiEligibleLop.totalDeductions,
        earnings: JSON.stringify(esiEligibleLop.earnings), deductions: JSON.stringify(esiEligibleLop.deductions), taxBreakup: JSON.stringify(esiEligibleLop.taxBreakup),
        employee: { employeeCode: "EMP002", firstName: "Neha", lastName: "Roy", uan: "1002", esiNumber: "31001", bankAccountNumber: "", bankIfsc: "", bankName: "", pan: "", taxRegime: "NEW" },
      },
      {
        id: "ps_epf", gross: customEpf.gross, netPay: customEpf.netPay, totalEarnings: customEpf.totalEarnings, totalDeductions: customEpf.totalDeductions,
        earnings: JSON.stringify(customEpf.earnings), deductions: JSON.stringify(customEpf.deductions), taxBreakup: JSON.stringify(customEpf.taxBreakup),
        employee: { employeeCode: "EMP003", firstName: "Kiran", lastName: "Das", uan: "1003", esiNumber: "", bankAccountNumber: "", bankIfsc: "", bankName: "", pan: "", taxRegime: "NEW" },
      },
    ]

    const esiRes = await payrollExportGet(
      authedReq("http://acme.localhost:3000/api/v1/tenant/payroll/runs/run_1/export?type=esi"),
      { params: Promise.resolve({ id: "run_1" }) },
    )
    expect(esiRes.status).toBe(200)
    const esiLines = (await esiRes.text()).split("\r\n")
    // line 0 is the honesty preview banner; data starts at line 1
    expect(esiLines[0]).toContain("WORKZENHR PREVIEW")
    expect(esiLines[0]).toContain("NOT an official statutory filing")
    expect(esiLines[2]).toContain("EMP001,Rohan Shah,,Rohan,16667,0,0,0,Above ESI wage ceiling")
    expect(esiLines[3]).toContain("EMP002,Neha Roy,31001,Neha,14000,14000,105,455,")

    const ecrRes = await payrollExportGet(
      authedReq("http://acme.localhost:3000/api/v1/tenant/payroll/runs/run_1/export?type=ecr"),
      { params: Promise.resolve({ id: "run_1" }) },
    )
    expect(ecrRes.status).toBe(200)
    const ecrLines = (await ecrRes.text()).trim().split("\r\n")
    expect(ecrLines[0]).toContain("WORKZENHR PREVIEW")
    // Custom EPF rule: wageCeiling 20000, employee 10% = 2000, employer 10% = 2000.
    // EPS 8.33% of EPS wages (20000, under the ₹25k ceiling since Oct 2026) = 1666, diff = 334.
    expect(ecrLines[3]).toBe("1003#~#Kiran Das#~#50000#~#20000#~#20000#~#20000#~#2000#~#1666#~#334#~#0#~#0")
  })

  test("payroll run PATCH resolves HR_ADMIN deadlock, keeps separation of duties, and enforces payroll module gate", async () => {
    // Approval now requires payslips to exist and to match the run totals.
    dbState.payrollRuns = [{ id: "run_1", tenantId: "ten_1", period: "2026-11", status: "DRAFT", totalNet: 100000, employeeCount: 1 }]
    dbState.payrollRevisions = [{ id: "rev_1", tenantId: "ten_1", payrollRunId: "run_1", status: "APPROVED", snapshotHash: "hash_1", version: 1 }]
    dbState.payslips = [{
      id: "ps_1",
      tenantId: "ten_1",
      payrollRunId: "run_1",
      employeeId: "emp_1",
      netPay: 50000,
      employee: { employeeCode: "EMP001", pan: "ABCDE1234F", uan: "100000000001", bankAccountNumber: "1234567890", bankIfsc: "HDFC0001234" },
    }]

    // HR_ADMIN on PROFESSIONAL plan CAN approve
    dbState.session = { kind: "TENANT", role: "HR_ADMIN", employeeId: "emp_hr", planCode: "PROFESSIONAL", subStatus: "ACTIVE" }
    const approveRes = await payrollRunPatch(
      authedReq("http://acme.localhost:3000/api/v1/tenant/payroll/runs/run_1", { method: "PATCH", body: JSON.stringify({ action: "approve" }) }),
      { params: Promise.resolve({ id: "run_1" }) },
    )
    expect(approveRes.status).toBe(200)

    // HR_ADMIN on STARTER plan is blocked by payroll plan gate (402)
    dbState.session = { kind: "TENANT", role: "HR_ADMIN", employeeId: "emp_hr", planCode: "STARTER", subStatus: "ACTIVE" }
    const starterRes = await payrollRunPatch(
      authedReq("http://acme.localhost:3000/api/v1/tenant/payroll/runs/run_1", { method: "PATCH", body: JSON.stringify({ action: "approve" }) }),
      { params: Promise.resolve({ id: "run_1" }) },
    )
    expect(starterRes.status).toBe(402)

    // PAYROLL_ADMIN cannot approve (separation of duties), but CAN cancel
    dbState.session = { kind: "TENANT", role: "PAYROLL_ADMIN", employeeId: "emp_pay", planCode: "PROFESSIONAL", subStatus: "ACTIVE" }
    const payApproveRes = await payrollRunPatch(
      authedReq("http://acme.localhost:3000/api/v1/tenant/payroll/runs/run_1", { method: "PATCH", body: JSON.stringify({ action: "approve" }) }),
      { params: Promise.resolve({ id: "run_1" }) },
    )
    expect(payApproveRes.status).toBe(403)

    const cancelRes = await payrollRunPatch(
      authedReq("http://acme.localhost:3000/api/v1/tenant/payroll/runs/run_1", { method: "PATCH", body: JSON.stringify({ action: "cancel" }) }),
      { params: Promise.resolve({ id: "run_1" }) },
    )
    expect(cancelRes.status).toBe(200)

    // payslips/[id] shares HR_MANAGER parity with runs/[id]/payslips/[pid]:
    // both routes resolve through the shared, tenant-scoped payslip loader.
    const loader = readFileSync(join(root, "apps/web/src/lib/server/payslip.ts"), "utf8")
    // The role set now lives in lib/roles.ts — the loader must reference it, not
    // carry its own copy.
    expect(loader).toContain("PAYROLL_STAFF_ROLES")
    expect(loader).toContain("@/lib/roles")
    expect(readFileSync(join(root, "apps/web/src/lib/roles.ts"), "utf8")).toContain('"HR_MANAGER"')
    expect(loader).toContain("tenantId: tid")
    expect(readFileSync(join(root, "apps/web/src/app/api/v1/tenant/payroll/payslips/[id]/route.ts"), "utf8")).toContain("loadPayslipForViewer")
    expect(typeof payslipHtmlGet).toBe("function")
  })

  test("platform tenants accepts custom active plans + forwards metadata, and overview excludes SUSPENDED/DELETED from MRR", async () => {
    dbState.session = { kind: "PLATFORM", role: "SUPER_ADMIN" }
    dbState.plans = [{ id: "plan_custom", code: "ENTERPRISE_CUSTOM", name: "Enterprise Custom", isActive: true, trialDays: 14, priceMonthly: 100, priceAnnual: 1000, features: "[]" }]

    const createRes = await platformTenantPost(authedReq("http://admin.localhost:3000/api/v1/platform/tenants", {
      method: "POST",
      body: JSON.stringify({
        name: "Custom Corp",
        slug: "customcorp",
        ownerName: "Lead User",
        ownerEmail: "lead@customcorp.com",
        ownerPhone: "9876543210",
        companySize: "51-200",
        industry: "FinTech",
        password: "Password123",
        planCode: "enterprise_custom",
        trial: true,
      }),
    }, "admin.localhost:3000"))
    expect(createRes.status).toBe(201)
    expect(dbState.captured.tenantCreatedSettings?.ownerPhone).toBe("9876543210")
    expect(dbState.captured.tenantCreatedSettings?.companySize).toBe("51-200")
    expect(dbState.captured.tenantCreatedSettings?.industry).toBe("FinTech")

    dbState.tenants = [
      { id: "ten_act", slug: "act", name: "Active Co", status: "ACTIVE", createdAt: new Date(), ownerEmail: "a@a.com", deletedAt: null },
      { id: "ten_sus", slug: "sus", name: "Suspended Co", status: "SUSPENDED", createdAt: new Date(), ownerEmail: "s@s.com", deletedAt: null },
    ]
    dbState.employees = [
      { tenantId: "ten_act", count: 10 },
      { tenantId: "ten_sus", count: 50 },
    ]
    dbState.subscriptions = [
      { tenantId: "ten_act", status: "ACTIVE", billingCycle: "MONTHLY", cancelledAt: null, plan: { code: "ENTERPRISE_CUSTOM", priceMonthly: 100, priceAnnual: 1000 } },
      { tenantId: "ten_sus", status: "ACTIVE", billingCycle: "MONTHLY", cancelledAt: null, plan: { code: "ENTERPRISE_CUSTOM", priceMonthly: 100, priceAnnual: 1000 } },
    ]
    const ovRes = await platformOverviewGet(authedReq("http://admin.localhost:3000/api/v1/platform/overview", {}, "admin.localhost:3000"))
    expect(ovRes.status).toBe(200)
    const ovBody = await ovRes.json()
    expect(ovBody.stats.mrr).toBe(1000)
    expect(ovBody.stats.activePaid).toBe(1)
  })

  test("document download aligns RECRUITER access and preserves file extensions without duplication", async () => {
    const key = "ten_1/test-offer.pdf"
    await putDocument(key, Buffer.from("%PDF-1.4"), "application/pdf")
    try {
      dbState.session = { kind: "TENANT", role: "RECRUITER", employeeId: "emp_rec" }
      dbState.documents = [
        { id: "doc_hr", tenantId: "ten_1", name: "Offer Letter", mimeType: "application/pdf", fileName: key, accessLevel: "HR", employeeId: "emp_other" },
        { id: "doc_named", tenantId: "ten_1", name: "Handbook.pdf", mimeType: "application/pdf", fileName: key, accessLevel: "SELF", employeeId: null },
        { id: "doc_admin", tenantId: "ten_1", name: "Board Minutes", mimeType: "application/pdf", fileName: key, accessLevel: "ADMIN_ONLY", employeeId: null },
      ]

      const hrRes = await documentDownloadGet(
        authedReq("http://acme.localhost:3000/api/v1/tenant/documents/doc_hr"),
        { params: Promise.resolve({ id: "doc_hr" }) },
      )
      expect(hrRes.status).toBe(200)
      expect(hrRes.headers.get("content-disposition")).toBe('attachment; filename="Offer Letter.pdf"')

      const namedRes = await documentDownloadGet(
        authedReq("http://acme.localhost:3000/api/v1/tenant/documents/doc_named"),
        { params: Promise.resolve({ id: "doc_named" }) },
      )
      expect(namedRes.status).toBe(200)
      expect(namedRes.headers.get("content-disposition")).toBe('attachment; filename="Handbook.pdf"')

      const adminRes = await documentDownloadGet(
        authedReq("http://acme.localhost:3000/api/v1/tenant/documents/doc_admin"),
        { params: Promise.resolve({ id: "doc_admin" }) },
      )
      expect(adminRes.status).toBe(403)
    } finally {
      await deleteDocument(key, "ten_1")
    }
  })
})
