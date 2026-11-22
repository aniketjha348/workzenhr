import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const patchSchema = z.object({
  status: z.enum(["SCHEDULED", "COMPLETED", "CANCELLED"]).optional(),
  feedback: z.string().max(1000).optional().nullable(),
  rating: z.number().int().min(1).max(5).optional().nullable(),
  scheduledFor: z.string().optional(),
  mode: z.enum(["VIDEO", "PHONE", "ONSITE"]).optional(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const { id } = await params
  const tid = ctx.tenant.id
  const interview = await db.interview.findFirst({ where: { id, tenantId: tid }, include: { application: { include: { candidate: true } } } })
  if (!interview) throw new ApiError(404, "Interview not found")
  const body = await parseBody(req, patchSchema)

  const data = { ...body, completedAt: body.status === "COMPLETED" ? new Date() : interview.completedAt }
  if (body.status === "COMPLETED" && body.rating && interview.application) {
    await db.application.update({ where: { id: interview.applicationId }, data: { rating: body.rating, notes: body.feedback || interview.application.notes } })
  }
  await db.interview.update({ where: { id }, data })
  await auditTenant(tid, ctx.user, "interview.updated", { entityType: "Interview", entityId: id, meta: body as Record<string, unknown> })
  return ok({ ok: true, message: body.status === "COMPLETED" ? `Feedback recorded for ${interview.application?.candidate.firstName}'s interview.` : "Interview updated." })
})
