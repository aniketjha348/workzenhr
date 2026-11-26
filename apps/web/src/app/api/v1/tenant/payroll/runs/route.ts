import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { payrollPeriodSchema } from "@/lib/payroll-engine/validation"
import { localNow } from "@/lib/time-ist"
import { dispatchPayrollJob, payrollQueueReady, hasPayrollConsumer } from "@/lib/server/queue"
import {
  preparePayrollRun,
  persistNewPayrollRun,
  estimatePayrollSize,
} from "@/lib/server/payroll-run"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const tid = ctx.tenant.id
  const runs = await db.payrollRun.findMany({ where: { tenantId: tid }, orderBy: { period: "desc" } })
  return ok({ runs })
})

const createSchema = z.object({
  period: payrollPeriodSchema,
  note: z.string().max(200).optional(),
  /** Payroll is allowed to proceed with employees who have no attendance yet. */
  confirmMissingAttendance: z.boolean().default(false),
  /**
   * Force background execution even for a small payroll (or force it inline).
   * Omitted: the size threshold below decides.
   */
  async: z.boolean().optional(),
})

/**
 * Payrolls at or above this size are computed in the worker container instead of
 * inside the HTTP request (CPU work in a request blocks the event loop for every
 * other tenant on the instance). Smaller payrolls stay synchronous so preflight
 * problems — missing attendance, no structures — come back as a normal 4xx.
 */
const ASYNC_MIN_EMPLOYEES = Number(process.env.PAYROLL_ASYNC_MIN_EMPLOYEES || 25)

// Create a draft payroll run and PROCESS (compute) it.
// Approving + marking paid are separate, permissioned steps.
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  const existing = await db.payrollRun.findUnique({ where: { tenantId_period: { tenantId: tid, period: body.period } } })
  if (existing) throw new ApiError(409, `A payroll run for ${body.period} already exists (${existing.status.toLowerCase()})`)
  if (body.period > localNow(ctx.tenant.timezone).date.slice(0, 7)) {
    throw new ApiError(422, "Payroll cannot be processed for a future period", "FUTURE_PERIOD")
  }

  const size = await estimatePayrollSize(tid)
  const wantsAsync = body.async ?? size >= ASYNC_MIN_EMPLOYEES

  // Async only when a consumer is proven to exist. A deployment that sets
  // REDIS_URL but forgets the worker container must not park payroll in a queue
  // nobody drains (that returns 202 with an empty run that never completes).
  if (wantsAsync && payrollQueueReady() && (await hasPayrollConsumer())) {
    // Create an empty DRAFT run first so the caller has a stable id to poll,
    // then hand the computation to the worker (same DB, same code path).
    const queuedRun = await db.payrollRun
      .create({
        data: {
          tenantId: tid,
          period: body.period,
          status: "DRAFT",
          processedBy: ctx.user.email,
          note: body.note ?? null,
        },
      })
      .catch((e: unknown) => {
        // One run per tenant per period (unique index) — answer with the same
        // 409 the inline path gives instead of a raw Prisma 500.
        if ((e as { code?: string }).code === "P2002") {
          throw new ApiError(409, `A payroll run for ${body.period} already exists`, "DUPLICATE_RUN")
        }
        throw e
      })
    const dispatched = await dispatchPayrollJob({
      tenantId: tid,
      payrollRunId: queuedRun.id,
      period: body.period,
      initiatorEmail: ctx.user.email,
      confirmMissingAttendance: body.confirmMissingAttendance,
    })
    if (dispatched.queued) {
      await auditTenant(tid, ctx.user, "payroll.queued", {
        entityType: "PayrollRun",
        entityId: queuedRun.id,
        meta: { period: body.period, employees: size, jobId: dispatched.jobId },
      })
      return ok(
        {
          ok: true,
          queued: true,
          jobId: dispatched.jobId,
          run: queuedRun,
          message: `${size} employees queued for ${body.period}. Payslips appear here as soon as the payroll worker finishes.`,
        },
        202,
      )
    }
    // Dispatch failed (Redis vanished between the check and the add): do not
    // leave an empty run behind — remove it and fall through to inline compute.
    await db.payrollRun.delete({ where: { id: queuedRun.id } }).catch(() => {})
  }

  const prepared = await preparePayrollRun({
    tenantId: tid,
    period: body.period,
    confirmMissingAttendance: body.confirmMissingAttendance,
  })
  const updated = await persistNewPayrollRun(prepared, {
    tenantId: tid,
    period: body.period,
    note: body.note,
    actorEmail: ctx.user.email,
  })

  await auditTenant(tid, ctx.user, "payroll.processed", {
    entityType: "PayrollRun",
    entityId: updated.id,
    meta: {
      period: body.period,
      employees: prepared.payslipRows.length,
      net: prepared.totals.net,
      rules: prepared.ruleStamps,
      employeesWithLop: prepared.employeesWithLop,
      missingAttendance: prepared.warnings.missingAttendance.length,
      failures: prepared.failures.length,
    },
  })

  return ok(
    {
      ok: true,
      queued: false,
      run: updated,
      message: `Processed ${prepared.payslipRows.length} payslips for ${body.period}${prepared.employeesWithLop ? ` (${prepared.employeesWithLop} prorated for LOP/joining)` : ""}.`,
      ruleStamps: prepared.ruleStamps,
      warnings: {
        missingAttendance: prepared.warnings.missingAttendance,
        failed: prepared.failures,
        exitedWithoutExitDate: prepared.warnings.exitedWithoutExitDate,
        missingRuleKeys: prepared.warnings.missingRuleKeys,
      },
    },
    201,
  )
})
