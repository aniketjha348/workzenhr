import { HR_ROLES } from "@/lib/roles"
import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, pageParams, enumParam } from "@/lib/server/api"
import {canManageEmployee, employeeScope, employeeScopeWhere} from "@/lib/server/authorization"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "performance:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["ACTIVE", "ACHIEVED", "AT_RISK", "CLOSED"] as const, "status")
  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const scope = await employeeScope(ctx, HR_ROLES)
  const where = {
    tenantId: tid,
    ...employeeScopeWhere(scope),
    ...(status ? { status } : {}),
    ...(isEmployeeOnly ? { employeeId: ctx.user.employeeId || "none" } : {}),
  }
  const [total, goals] = await Promise.all([
    db.goal.count({ where }),
    db.goal.findMany({
      where, orderBy: { updatedAt: "desc" }, skip, take,
      include: { employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true } } },
    }),
  ])
  return ok({ total, page, pageSize, goals })
})

const createSchema = z.object({
  employeeId: z.string().min(1),
  title: z.string().min(2).max(120),
  description: z.string().max(600).optional().nullable(),
  metric: z.string().max(60).optional().nullable(),
  target: z.string().max(60).optional().nullable(),
  dueDate: z.string().optional().nullable(),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "performance:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  const employee = await db.employee.findFirst({ where: { id: body.employeeId, tenantId: tid, deletedAt: null } })
  if (!employee) throw new ApiError(404, "Employee not found")
  if (body.employeeId !== ctx.user.employeeId && !(await canManageEmployee(ctx, body.employeeId))) {
    throw new ApiError(403, "You can only assign goals to yourself and your team", "NO_PERMISSION")
  }
  const goal = await db.goal.create({ data: { tenantId: tid, employeeId: body.employeeId, title: body.title, description: body.description || null, metric: body.metric || null, target: body.target || null, dueDate: body.dueDate || null } })
  return ok({ ok: true, goal, message: `Goal assigned to ${employee.firstName}.` }, 201)
})
