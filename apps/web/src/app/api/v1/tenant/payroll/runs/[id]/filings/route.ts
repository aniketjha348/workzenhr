import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"

const patchSchema = z.object({
  kind: z.enum(["EPF_ECR", "ESIC", "PT", "TDS"]),
  period: z.string().regex(/^\d{4}-\d{2}$/),
  status: z.enum(["PREPARED", "FILED", "ACKNOWLEDGED"]),
  fileRef: z.string().max(300).optional(),
  trrn: z.string().max(80).optional(),
  ackNumber: z.string().max(80).optional(),
  note: z.string().max(300).optional(),
})

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const { id } = await params
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  const filings = await db.statutoryFiling.findMany({
    where: { tenantId: ctx.tenant.id, payrollRunId: id },
    orderBy: { createdAt: "desc" },
  })
  return ok({ filings })
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id
  const body = await parseBody(req, patchSchema)
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  if (run.status !== "LOCKED" && run.status !== "PAID") {
    throw new ApiError(409, "Filings can only be recorded after payroll lock", "RUN_NOT_LOCKED")
  }
  const filing = await db.statutoryFiling.upsert({
    where: {
      tenantId_payrollRunId_kind_period: {
        tenantId: tid,
        payrollRunId: id,
        kind: body.kind,
        period: body.period,
      },
    },
    create: {
      tenantId: tid,
      payrollRunId: id,
      kind: body.kind,
      period: body.period,
      status: body.status,
      fileRef: body.fileRef ?? null,
      trrn: body.trrn ?? null,
      ackNumber: body.ackNumber ?? null,
      note: body.note ?? null,
      filedAt: body.status === "PREPARED" ? null : new Date(),
    },
    update: {
      status: body.status,
      ...(body.fileRef !== undefined ? { fileRef: body.fileRef } : {}),
      ...(body.trrn !== undefined ? { trrn: body.trrn } : {}),
      ...(body.ackNumber !== undefined ? { ackNumber: body.ackNumber } : {}),
      ...(body.note !== undefined ? { note: body.note } : {}),
      filedAt: body.status === "PREPARED" ? null : new Date(),
    },
  })
  await auditTenant(tid, ctx.user, "payroll.filing.updated", {
    entityType: "StatutoryFiling",
    entityId: filing.id,
    meta: { payrollRunId: id, kind: filing.kind, status: filing.status },
  })
  return ok({ filing })
})
