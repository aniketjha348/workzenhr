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
  "Subscription", "Payment", "TenantUser", "Employee", "Department", "Designation", "Shift",
  "AttendanceRecord", "LeaveType", "LeaveRequest", "LeaveBalance", "Holiday", "SalaryStructure",
  "PayrollRule", "PayrollRun", "Payslip", "JobOpening", "Candidate", "Application", "Interview",
  "PerformanceReview", "Goal", "Announcement", "DocumentFile", "NotificationMsg", "TenantAuditLog", "TenantSetting",
])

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

function createDb(): PrismaClient {
  const base = new PrismaClient({ log: ["query"] })
  const extended = base.$extends({
    query: {
      $allModels: {
        findMany({ model, operation, args }) {
          assertTenantScope(model, args?.where, "findMany")
          return operation(args)
        },
        findFirst({ model, operation, args }) {
          assertTenantScope(model, args?.where, "findFirst")
          return operation(args)
        },
        count({ model, operation, args }) {
          assertTenantScope(model, args?.where, "count")
          return operation(args)
        },
        aggregate({ model, operation, args }) {
          assertTenantScope(model, args?.where, "aggregate")
          return operation(args)
        },
        groupBy({ model, operation, args }) {
          // platform-wide reporting groups BY tenantId — tenant-separated by construction
          const by = (args?.by ?? []) as string[]
          if (TENANT_OWNED_MODELS.has(model) && !isScoped(args?.where) && !by.includes("tenantId")) {
            throw new Error(`[tenant-isolation] ${model}.groupBy() must scope by tenantId (where or by).`)
          }
          return operation(args)
        },
        createMany({ model, operation, args }) {
          if (TENANT_OWNED_MODELS.has(model)) {
            const data = args?.data as unknown
            const rows = Array.isArray(data) ? data : [data]
            for (const row of rows) {
              if (row == null || typeof row !== "object" || !("tenantId" in (row as Record<string, unknown>))) {
                throw new Error(`[tenant-isolation] ${model}.createMany() row is missing tenantId.`)
              }
            }
          }
          return operation(args)
        },
        updateMany({ model, operation, args }) {
          assertTenantScope(model, args?.where, "updateMany")
          return operation(args)
        },
        deleteMany({ model, operation, args }) {
          assertTenantScope(model, args?.where, "deleteMany")
          return operation(args)
        },
      },
    },
  })
  // The extended client keeps the PrismaClient surface (model ops, $transaction)
  return extended as unknown as PrismaClient
}

const globalForPrisma = globalThis as unknown as {
  prisma: PrismaClient | undefined
}

export const db = globalForPrisma.prisma ?? createDb()

if (process.env.NODE_ENV !== "production") globalForPrisma.prisma = db
