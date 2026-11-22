import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const schema = z.object({ name: z.string().min(1).max(60), description: z.string().max(200).optional().nullable() })

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "org:read")
  const tid = ctx.tenant.id
  const depts = await db.department.findMany({
    where: { tenantId: tid },
    include: { head: { select: { id: true, firstName: true, lastName: true } }, designations: { select: { id: true, title: true } } },
    orderBy: { name: "asc" },
  })
  const counts = await db.employee.groupBy({ by: ["departmentId"], where: { tenantId: tid, deletedAt: null }, _count: { _all: true } })
  return ok({ departments: depts.map((d) => ({ ...d, employeeCount: counts.find((c) => c.departmentId === d.id)?._count._all || 0 })) })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "org:manage")
  const body = await parseBody(req, schema)
  const dupe = await db.department.findFirst({ where: { tenantId: ctx.tenant.id, name: body.name } })
  if (dupe) throw new ApiError(409, "A department with this name already exists")
  const dept = await db.department.create({ data: { tenantId: ctx.tenant.id, ...body } })
  await auditTenant(ctx.tenant.id, ctx.user, "department.created", { entityType: "Department", entityId: dept.id, meta: { name: body.name } })
  return ok({ ok: true, department: dept }, 201)
})
