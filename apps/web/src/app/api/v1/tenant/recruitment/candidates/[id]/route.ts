import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({
  firstName: z.string().min(1).max(50).optional(),
  lastName: z.string().min(1).max(50).optional(),
  email: z.string().email().optional(),
  phone: z.string().max(20).nullable().optional(),
  source: z.enum(["CAREER_PAGE", "REFERRAL", "LINKEDIN", "AGENCY"]).optional(),
  resumeName: z.string().max(120).nullable().optional(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const candidate = await db.candidate.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!candidate) throw new ApiError(404, "Candidate not found")
  await db.candidate.update({ where: { id }, data: body })
  await auditTenant(ctx.tenant.id, ctx.user, "candidate.updated", { entityType: "Candidate", entityId: id })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const { id } = await params
  const candidate = await db.candidate.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!candidate) throw new ApiError(404, "Candidate not found")
  const apps = await db.application.count({ where: { tenantId: ctx.tenant.id, candidateId: id } })
  if (apps > 0) throw new ApiError(409, "Candidate has applications — remove them from pipelines first")
  await db.candidate.delete({ where: { id } })
  await auditTenant(ctx.tenant.id, ctx.user, "candidate.deleted", { entityType: "Candidate", entityId: id })
  return ok({ ok: true })
})
