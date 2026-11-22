import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, pageParams } from "@/lib/server/api"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "performance:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = url.searchParams.get("status") || ""
  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const where = {
    tenantId: tid,
    ...(status ? { status } : {}),
    ...(isEmployeeOnly ? { employeeId: ctx.user.employeeId || "none" } : {}),
  }
  const [total, reviews] = await Promise.all([
    db.performanceReview.count({ where }),
    db.performanceReview.findMany({
      where, orderBy: { createdAt: "desc" }, skip, take,
      include: {
        employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } } },
      },
    }),
  ])
  return ok({ total, page, pageSize, reviews })
})

const createSchema = z.object({
  employeeId: z.string().min(1),
  cycle: z.string().min(2).max(20),
  reviewerId: z.string().optional().nullable(),
  dueDate: z.string().optional().nullable(),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "performance:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  const employee = await db.employee.findFirst({ where: { id: body.employeeId, tenantId: tid, deletedAt: null } })
  if (!employee) throw new ApiError(404, "Employee not found")
  if (body.reviewerId) {
    const reviewer = await db.employee.findFirst({ where: { id: body.reviewerId, tenantId: tid, deletedAt: null } })
    if (!reviewer) throw new ApiError(422, "Invalid reviewer")
  }
  const review = await db.performanceReview.create({
    data: { tenantId: tid, employeeId: body.employeeId, cycle: body.cycle, reviewerId: body.reviewerId || null, dueDate: body.dueDate || null, status: "ACTIVE" },
  })
  return ok({ ok: true, review, message: `Review started for ${employee.firstName} (${body.cycle}).` }, 201)
})
