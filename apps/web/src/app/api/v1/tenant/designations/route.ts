import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"

const schema = z.object({ title: z.string().min(1).max(60), level: z.number().int().min(1).max(15).default(1), departmentId: z.string().optional().nullable() })

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "org:read")
  const desigs = await db.designation.findMany({
    where: { tenantId: ctx.tenant.id },
    include: { department: { select: { id: true, name: true } } },
    orderBy: [{ level: "desc" }, { title: "asc" }],
  })
  const counts = await db.employee.groupBy({ by: ["designationId"], where: { tenantId: ctx.tenant.id, deletedAt: null }, _count: { _all: true } })
  return ok({ designations: desigs.map((d) => ({ ...d, employeeCount: counts.find((c) => c.designationId === d.id)?._count._all || 0 })) })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "org:manage")
  const body = await parseBody(req, schema)
  const dupe = await db.designation.findFirst({ where: { tenantId: ctx.tenant.id, title: body.title } })
  if (dupe) throw new ApiError(409, "A designation with this title already exists")
  if (body.departmentId) {
    const dept = await db.department.findFirst({ where: { id: body.departmentId, tenantId: ctx.tenant.id } })
    if (!dept) throw new ApiError(422, "Department not found in this workspace")
  }
  const desig = await db.designation.create({ data: { tenantId: ctx.tenant.id, ...body } })
  await auditTenant(ctx.tenant.id, ctx.user, "designation.created", { entityType: "Designation", entityId: desig.id })
  return ok({ ok: true, designation: desig }, 201)
})
