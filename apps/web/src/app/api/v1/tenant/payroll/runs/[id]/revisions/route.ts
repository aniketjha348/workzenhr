import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { createRevision, listRevisions } from "@/lib/server/payroll-revision-service"

const postSchema = z.object({
  action: z.literal("create"),
  changeSummary: z.string().max(300).optional(),
})

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  return ok({ revisions: await listRevisions({ tenantId: tid, payrollRunId: id }) })
})

export const POST = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const { id } = await params
  const body = await parseBody(req, postSchema)
  const revision = await createRevision({
    tenantId: ctx.tenant.id,
    payrollRunId: id,
    actorEmail: ctx.user.email,
    changeSummary: body.changeSummary,
  })
  await auditTenant(ctx.tenant.id, ctx.user, "payroll.revision.created", {
    entityType: "PayrollRevision",
    entityId: revision.id,
    meta: { payrollRunId: id, version: revision.version, hash: revision.snapshotHash },
  })
  return ok({ revision }, 201)
})
