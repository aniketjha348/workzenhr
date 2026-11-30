import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"

const patchSchema = z.object({
  employeeId: z.string().min(1),
  status: z.enum(["ACTIVE", "SKIPPED", "HELD"]).optional(),
  paidDays: z.number().int().min(0).max(31).optional(),
  lopDays: z.number().min(0).max(31).optional(),
  overtime: z.number().int().min(0).optional(),
  adjustments: z.array(z.record(z.string(), z.unknown())).optional(),
  note: z.string().max(300).optional(),
})

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const { id } = await params
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  const items = await db.payRunItem.findMany({
    where: { tenantId: ctx.tenant.id, payrollRunId: id },
    orderBy: { employeeId: "asc" },
  })
  return ok({ items })
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id
  const body = await parseBody(req, patchSchema)
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  if (run.status === "PAID" || run.status === "LOCKED") {
    throw new ApiError(409, "Paid or locked runs cannot be edited", "RUN_LOCKED")
  }
  const item = await db.payRunItem.upsert({
    where: { tenantId_payrollRunId_employeeId: { tenantId: tid, payrollRunId: id, employeeId: body.employeeId } },
    create: {
      tenantId: tid,
      payrollRunId: id,
      employeeId: body.employeeId,
      status: body.status ?? "ACTIVE",
      paidDays: body.paidDays ?? null,
      lopDays: body.lopDays ?? null,
      overtime: body.overtime ?? null,
      adjustments: JSON.stringify(body.adjustments ?? []),
      note: body.note ?? null,
    },
    update: {
      ...(body.status ? { status: body.status } : {}),
      ...(body.paidDays !== undefined ? { paidDays: body.paidDays } : {}),
      ...(body.lopDays !== undefined ? { lopDays: body.lopDays } : {}),
      ...(body.overtime !== undefined ? { overtime: body.overtime } : {}),
      ...(body.adjustments ? { adjustments: JSON.stringify(body.adjustments) } : {}),
      ...(body.note !== undefined ? { note: body.note } : {}),
    },
  })
  await auditTenant(tid, ctx.user, "payroll.item.updated", {
    entityType: "PayRunItem",
    entityId: item.id,
    meta: { payrollRunId: id, employeeId: body.employeeId, status: item.status },
  })
  return ok({ item })
})
