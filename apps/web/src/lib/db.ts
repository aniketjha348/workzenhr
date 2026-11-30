// ---------------------------------------------------------------------------
// Prisma client with APP-LAYER TENANT ISOLATION (defense-in-depth).
//
// Runtime database: SQLite (this sandbox). Production target: PostgreSQL
// (prisma/schema.postgres.prisma). Database-level Row-Level Security is NOT
// shipped yet — the app-layer guard below is the only enforced isolation.
//
// This extension enforces the same invariant the RLS policies enforce at the
// database level: BULK operations on tenant-owned models MUST be scoped by
// tenantId. A query that forgot its tenant scope fails loudly here instead of
// silently leaking rows across tenants. Single-record operations by unique id
// remain allowed — every route verifies tenant ownership when fetching
// (findFirst({ where: { id, tenantId } }) pattern) before mutating.
//
// Platform aggregates (groupBy by tenantId) are explicitly allowed: grouping
// by tenantId is inherently tenant-separated reporting.
// ---------------------------------------------------------------------------
import { PrismaClient, type Prisma } from "@prisma/client"
import { currentTenantId } from "@/lib/server/tenant-context"

const TENANT_OWNED_MODELS = new Set([
  "TenantUser", "Employee", "Department", "Designation", "Shift",
  "AttendanceRecord", "AttendanceCorrection", "LeaveType", "LeaveRequest", "LeaveBalance", "Holiday", "SalaryStructure",
  "PayrollRule", "SalaryTemplate", "PayrollRun", "PayRunItem", "StatutoryFiling", "PayrollRevision", "PayrollReview", "Payslip", "JobOpening", "Candidate", "Application", "Interview",
  "PerformanceReview", "Goal", "Announcement", "DocumentFile", "NotificationMsg", "TenantAuditLog", "TenantSetting",
])

/** Exposed so a test can assert every model with a tenantId field is guarded. */
export function tenantOwnedModels(): string[] {
  return [...TENANT_OWNED_MODELS]
}
// NOTE: Subscription, Payment, PaymentOrder and OtpCode are deliberately excluded.
// They live in the PLATFORM database and are written by webhooks, platform admin
// and pre-authentication OTP flows that have no tenant context. Tenant-facing
// billing routes always scope by tenantId explicitly. Enforcing the bulk guard
// here would make every platform billing query throw.
//
// MAINTENANCE: tests/implicit-contracts.test.ts fails when a model gains a
// tenantId field without being listed here or in its documented exemption list.

/** True only for an unambiguous top-level tenant scope or an all-of AND scope. */
function isScoped(where: unknown): boolean {
  if (where == null || typeof where !== "object") return false
  const record = where as Record<string, unknown>
  if ("tenantId" in record && record.tenantId !== undefined) return true
  if (Array.isArray(record.AND) && record.AND.length > 0) return record.AND.every(isScoped)
  return false
}

function assertTenantScope(model: string, where: unknown, op: string): void {
  if (!TENANT_OWNED_MODELS.has(model)) return
  if (!isScoped(where)) {
    throw new Error(
      `[tenant-isolation] ${model}.${op}() is missing its tenantId scope — refusing an unscoped bulk operation. ` +
        `Add { tenantId } to the where clause (the tenant id always comes from the server-resolved session, never the client).`,
    )
  }
}

function createDb(): { db: PrismaClient; platformDb: PrismaClient } {
  const isDev = process.env.NODE_ENV === "development"
  const isPostgresRuntime = (process.env.DATABASE_URL || "").startsWith("postgres")
  const base = new PrismaClient({
    log: isDev ? ["warn", "error"] : ["error"],
  })
  const productionRuntime = process.env.NODE_ENV === "production" && process.env.NEXT_PHASE !== "phase-production-build"
  if (productionRuntime && !process.env.PLATFORM_DATABASE_URL) {
    throw new Error("PLATFORM_DATABASE_URL is required in production")
  }
  const platformBase = new PrismaClient({
    ...(process.env.PLATFORM_DATABASE_URL ? { datasources: { db: { url: process.env.PLATFORM_DATABASE_URL } } } : {}),
    log: isDev ? ["warn", "error"] : ["error"],
  })
  // Two planes, two roles: tenant queries run under RLS (FORCE ROW LEVEL
  // SECURITY), while auth and the platform console read tenant rows before a
  // tenant context exists. Sharing one role makes login return INVALID and every
  // platform read empty — a failure that looks like bad credentials.
  if (isPostgresRuntime && process.env.PLATFORM_DATABASE_URL && process.env.PLATFORM_DATABASE_URL === process.env.DATABASE_URL) {
    console.warn(
      "[db] PLATFORM_DATABASE_URL is identical to DATABASE_URL. On PostgreSQL the platform plane needs a BYPASSRLS role " +
        "(see doc/POSTGRES_RLS.md) or authentication and platform reads return no rows.",
    )
  }

  const extended = base.$extends({
    query: {
      $allModels: {
        findMany({ model, args, query }) {
          assertTenantScope(model, args?.where, "findMany")
          return query(args)
        },
        findFirst({ model, args, query }) {
          assertTenantScope(model, args?.where, "findFirst")
          return query(args)
        },
        count({ model, args, query }) {
          assertTenantScope(model, args?.where, "count")
          return query(args)
        },
        aggregate({ model, args, query }) {
          assertTenantScope(model, args?.where, "aggregate")
          return query(args)
        },
        groupBy({ model, args, query }) {
          // platform-wide reporting groups BY tenantId — tenant-separated by construction
          const by = (args?.by ?? []) as string[]
          if (TENANT_OWNED_MODELS.has(model) && !isScoped(args?.where) && !by.includes("tenantId")) {
            throw new Error(`[tenant-isolation] ${model}.groupBy() must scope by tenantId (where or by).`)
          }
          return query(args)
        },
        createMany({ model, args, query }) {
          if (TENANT_OWNED_MODELS.has(model)) {
            const data = args?.data as unknown
            const rows = Array.isArray(data) ? data : [data]
            for (const row of rows) {
              if (row == null || typeof row !== "object" || !("tenantId" in (row as Record<string, unknown>))) {
                throw new Error(`[tenant-isolation] ${model}.createMany() row is missing tenantId.`)
              }
            }
          }
          return query(args)
        },
        updateMany({ model, args, query }) {
          assertTenantScope(model, args?.where, "updateMany")
          return query(args)
        },
        deleteMany({ model, args, query }) {
          assertTenantScope(model, args?.where, "deleteMany")
          return query(args)
        },
      },
    },
  })
  const isPostgres = (process.env.DATABASE_URL || "").startsWith("postgres")

  async function setTenantContext(tx: Prisma.TransactionClient, tenantId: string): Promise<void> {
    await tx.$executeRaw`SELECT set_config('app.tenant_id', ${tenantId}, true)`
  }

  // PostgreSQL RLS is transaction-local. Every tenant request runs inside an
  // AsyncLocalStorage scope, and each model operation gets its own transaction
  // with app.tenant_id set before the query executes. Explicit transactions use
  // the callback form so the setting and all writes share one transaction.
  const scoped = new Proxy(extended as unknown as PrismaClient, {
    get(target, property, receiver) {
      if (property === "$transaction") {
        return async (input: unknown, options?: unknown) => {
          const tenantId = currentTenantId()
          if (!tenantId || !isPostgres) return target.$transaction(input as never, options as never)
          if (Array.isArray(input)) {
            throw new Error("[tenant-isolation] Use the callback form of $transaction for tenant requests")
          }
          return target.$transaction(async (tx) => {
            await setTenantContext(tx, tenantId)
            return (input as (client: Prisma.TransactionClient) => Promise<unknown>)(tx)
          }, options as never)
        }
      }

      const value = Reflect.get(target, property, receiver)
      if (!value || typeof value !== "object" || String(property).startsWith("$")) return value

      return new Proxy(value, {
        get(modelTarget, methodName, modelReceiver) {
          const method = Reflect.get(modelTarget, methodName, modelReceiver)
          if (typeof method !== "function") return method
          return (...args: unknown[]) => {
            const tenantId = currentTenantId()
            if (!tenantId || !isPostgres) return method.apply(modelTarget, args)
            return target.$transaction(async (tx) => {
              await setTenantContext(tx, tenantId)
              return (tx as unknown as Record<string, Record<string, (...params: unknown[]) => Promise<unknown>>>)[String(property)][String(methodName)](...args)
            })
          }
        },
      })
    },
  })

  return { db: scoped, platformDb: platformBase }
}

const globalForPrisma = globalThis as unknown as {
  prisma: PrismaClient | undefined
  platformPrisma: PrismaClient | undefined
}

const clients =
  globalForPrisma.prisma && globalForPrisma.platformPrisma
    ? { db: globalForPrisma.prisma, platformDb: globalForPrisma.platformPrisma }
    : createDb()

export const db = clients.db

/**
 * Unguarded client for PLATFORM-ADMIN surfaces only (requirePlatform-gated
 * routes, billing webhooks). Platform admins legitimately query across tenants
 * (overview counts, tenant detail, user directory); the tenant-isolation guard
 * would refuse those unscoped bulk reads. Tenant-facing routes must keep using
 * `db` so a forgotten tenantId scope still fails loudly.
 */
export const platformDb = clients.platformDb

// Always persist singletons across module re-evaluations to prevent connection leaks during traffic surges
globalForPrisma.prisma = db
globalForPrisma.platformPrisma = platformDb
