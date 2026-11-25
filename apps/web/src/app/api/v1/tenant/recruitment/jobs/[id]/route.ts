import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({
  title: z.string().min(2).max(80).optional(),
  departmentId: z.string().nullable().optional(),
  location: z.string().max(60).nullable().optional(),
  employmentType: z.enum(["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"]).optional(),
  openings: z.number().int().min(1).max(50).optional(),
  minSalary: z.number().int().min(0).nullable().optional(),
  maxSalary: z.number().int().min(0).nullable().optional(),
  description: z.string().max(2000).nullable().optional(),
  status: z.enum(["OPEN", "ON_HOLD", "CLOSED"]).optional(),
  hiringManagerId: z.string().nullable().optional(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const job = await db.jobOpening.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!job) throw new ApiError(404, "Job opening not found")
  if (body.departmentId) {
    const dept = await db.department.findFirst({ where: { id: body.departmentId, tenantId: ctx.tenant.id } })
    if (!dept) throw new ApiError(422, "Department not found in this workspace")
  }
  if (body.hiringManagerId) {
    const mgr = await db.employee.findFirst({ where: { id: body.hiringManagerId, tenantId: ctx.tenant.id, deletedAt: null } })
    if (!mgr) throw new ApiError(422, "Hiring manager not found in this workspace")
  }
  await db.jobOpening.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "job_opening.updated", { entityType: "JobOpening", entityId: id, meta: body as Record<string, unknown> })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const { id } = await params
  const job = await db.jobOpening.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!job) throw new ApiError(404, "Job opening not found")
  const apps = await db.application.count({ where: { tenantId: ctx.tenant.id, jobOpeningId: id } })
  if (apps > 0) {
    await db.jobOpening.update({ where: { id }, data: { status: "CLOSED" } })
    return ok({ ok: true, message: "Job has applications — closed instead of deleted." })
  }
  await db.jobOpening.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "job_opening.deleted", { entityType: "JobOpening", entityId: id })
  return ok({ ok: true })
})
