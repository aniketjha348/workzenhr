import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({
  stage: z.enum(["APPLIED", "SCREENING", "INTERVIEW", "OFFER", "HIRED", "REJECTED"]).optional(),
  rating: z.number().int().min(1).max(5).optional().nullable(),
  notes: z.string().max(500).optional().nullable(),
})

// move candidate through the pipeline
export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const { id } = await params
  const tid = ctx.tenant.id
  const app = await db.application.findFirst({ where: { id, tenantId: tid }, include: { candidate: true, jobOpening: true } })
  if (!app) throw new ApiError(404, "Application not found")
  const body = await parseBody(req, patchSchema)

  if (body.stage === "HIRED" && app.stage === "HIRED") throw new ApiError(409, "Candidate is already hired")
  await db.application.update({ where: { id }, data: { ...body, updatedAt: new Date() } })
  await auditTenant(tid, ctx.user, "application.stage_changed", {
    entityType: "Application", entityId: id,
    meta: { from: app.stage, to: body.stage || app.stage, candidate: `${app.candidate.firstName} ${app.candidate.lastName}`, job: app.jobOpening.title },
  })
  return ok({ ok: true, message: body.stage ? `${app.candidate.firstName} moved to ${body.stage}.` : "Application updated." })
})
