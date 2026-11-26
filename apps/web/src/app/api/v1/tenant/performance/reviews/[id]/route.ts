import { z } from "zod"
import { db } from "@/lib/db"
import { HR_ROLES, MANAGER_ROLES } from "@/lib/roles"

const WORKFORCE_MANAGER_ROLES: ReadonlySet<string> = new Set([...HR_ROLES, ...MANAGER_ROLES])
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { canManageEmployee } from "@/lib/server/authorization"

const patchSchema = z.object({
  status: z.enum(["DRAFT", "ACTIVE", "COMPLETED"]).optional(),
  selfRating: z.number().int().min(1).max(5).optional().nullable(),
  managerRating: z.number().int().min(1).max(5).optional().nullable(),
  overallRating: z.number().int().min(1).max(5).optional().nullable(),
  strengths: z.string().max(1000).optional().nullable(),
  improvements: z.string().max(1000).optional().nullable(),
  summary: z.string().max(1000).optional().nullable(),
  dueDate: z.string().optional().nullable(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "performance:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const review = await db.performanceReview.findFirst({ where: { id, tenantId: tid } })
  if (!review) throw new ApiError(404, "Review not found")
  const body = await parseBody(req, patchSchema)

  // employees can only fill their OWN self-rating; managers complete the rest
  if (ctx.user.role === "EMPLOYEE") {
    if (review.employeeId !== ctx.user.employeeId) throw new ApiError(403, "You can only update your own reviews")
    const allowed: Record<string, unknown> = {}
    if (body.selfRating !== undefined) allowed.selfRating = body.selfRating
    if (Object.keys(allowed).length === 0) throw new ApiError(403, "You can only submit your self-rating")
    await db.performanceReview.update({ where: { id }, data: allowed })
    return ok({ ok: true, message: "Self-rating submitted." })
  }

  if (!WORKFORCE_MANAGER_ROLES.has(ctx.user.role)) {
    throw new ApiError(403, "You do not have permission to update reviews")
  }
  if (!await canManageEmployee(ctx, review.employeeId)) {
    throw new ApiError(403, "You cannot update reviews for this employee", "NO_PERMISSION")
  }
  const data = { ...body, completedAt: body.status === "COMPLETED" ? new Date() : review.completedAt }
  await db.performanceReview.update({ where: { id }, data })
  await auditTenant(tid, ctx.user, "review.updated", { entityType: "PerformanceReview", entityId: id })
  return ok({ ok: true, message: body.status === "COMPLETED" ? "Review completed." : "Review updated." })
})
