import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody } from "@/lib/server/api"
import { canManageEmployee } from "@/lib/server/authorization"
import { can } from "@/lib/rbac"

const patchSchema = z.object({
  progress: z.number().int().min(0).max(100).optional(),
  status: z.enum(["ACTIVE", "ACHIEVED", "AT_RISK", "CLOSED"]).optional(),
  title: z.string().min(2).max(120).optional(),
  description: z.string().max(600).optional().nullable(),
  dueDate: z.string().optional().nullable(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "performance:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const goal = await db.goal.findFirst({ where: { id, tenantId: tid } })
  if (!goal) throw new ApiError(404, "Goal not found")
  const body = await parseBody(req, patchSchema)

  // employees update only their own goals (progress); managers any
  if (ctx.user.role === "EMPLOYEE") {
    if (goal.employeeId !== ctx.user.employeeId) throw new ApiError(403, "You can only update your own goals")
    const allowed: Record<string, unknown> = {}
    if (body.progress !== undefined) allowed.progress = body.progress
    if (Object.keys(allowed).length === 0) throw new ApiError(403, "You can only update goal progress")
    await db.goal.update({ where: { id }, data: { ...allowed, updatedAt: new Date() } })
    return ok({ ok: true, message: "Goal progress updated." })
  }
  if (!can(ctx.user.role, "performance:manage") || !await canManageEmployee(ctx, goal.employeeId)) {
    throw new ApiError(403, "You cannot update goals for this employee", "NO_PERMISSION")
  }
  await db.goal.update({ where: { id }, data: { ...body, updatedAt: new Date() } })
  return ok({ ok: true, message: "Goal updated." })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "performance:manage")
  const { id } = await params
  const goal = await db.goal.findFirst({ where: { id, tenantId: ctx.tenant.id } })
  if (!goal) throw new ApiError(404, "Goal not found")
  if (!await canManageEmployee(ctx, goal.employeeId)) {
    throw new ApiError(403, "You cannot delete goals for this employee", "NO_PERMISSION")
  }
  await db.goal.delete({ where: { id } })
  return ok({ ok: true, message: "Goal removed." })
})
