// ---------------------------------------------------------------------------
// Prisma client with APP-LAYER TENANT ISOLATION (defense-in-depth).
//
// Runtime database: SQLite (this sandbox). Production: PostgreSQL with
// Row-Level Security (prisma/schema.postgres.prisma + db/rls-policies.sql).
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
import { PrismaClient } from "@prisma/client"

const TENANT_OWNED_MODELS = new Set([
  "TenantUser", "Employee", "Department", "Designation", "Shift",
  "AttendanceRecord", "LeaveType", "LeaveRequest", "LeaveBalance", "Holiday", "SalaryStructure",
  "PayrollRule", "PayrollRun", "Payslip", "JobOpening", "Candidate", "Application", "Interview",
  "PerformanceReview", "Goal", "Announcement", "DocumentFile", "NotificationMsg", "TenantAuditLog", "TenantSetting",
])
// NOTE: Subscription and Payment are deliberately excluded. They are billing
// entities owned by the platform (webhooks + platform admin), and tenant-facing
// billing routes always scope by tenantId explicitly. Enforcing the bulk guard
// here would make every platform billing query throw.

/** True when the where-clause carries an explicit tenantId scope. */
function isScoped(where: unknown): boolean {
  if (where == null || typeof where !== "object") return false
  if ("tenantId" in (where as Record<string, unknown>)) return true
  // scopes composed with OR/AND still carry the tenantId key somewhere
  try {
    return JSON.stringify(where).includes('"tenantId"')
  } catch {
    return false
  }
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
  const base = new PrismaClient({
    log: isDev ? ["warn", "error"] : ["error"],
  })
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
  // The extended client keeps the PrismaClient surface (model ops, $transaction)
  return { db: extended as unknown as PrismaClient, platformDb: base }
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
