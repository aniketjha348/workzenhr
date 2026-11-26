import { z } from "zod"
import { db } from "@/lib/db"
import { ORG_ATTENDANCE_ROLES } from "@/lib/roles"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers, pageParams } from "@/lib/server/api"
import { currentEmployeeDepartment } from "@/lib/server/authorization"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "announcements:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url, 15)
  const canViewAll = ORG_ATTENDANCE_ROLES.has(ctx.user.role)
  const departmentId = canViewAll ? null : await currentEmployeeDepartment(ctx)
  const where = {
    tenantId: tid,
    ...(canViewAll ? {} : { publishedAt: { not: null }, OR: [{ audience: "ALL" as const }, { audience: "DEPARTMENT" as const, departmentId }] }),
  }
  const [announcements, depts, total] = await Promise.all([
    db.announcement.findMany({
      where,
      orderBy: [{ publishedAt: "desc" }, { createdAt: "desc" }],
      skip,
      take,
    }),
    db.department.findMany({
      where: { tenantId: tid },
      select: { id: true, name: true },
    }),
    db.announcement.count({ where }),
  ])
  const deptMap = new Map(depts.map((d) => [d.id, d]))
  const enriched = announcements.map((a) => ({
    ...a,
    department: a.departmentId ? deptMap.get(a.departmentId) || null : null,
  }))
  return ok({ total, page, pageSize, announcements: enriched })
})

const createSchema = z.object({
  title: z.string().min(2).max(120),
  body: z.string().min(2).max(4000),
  audience: z.enum(["ALL", "DEPARTMENT"]).default("ALL"),
  departmentId: z.string().optional().nullable(),
  priority: z.enum(["NORMAL", "HIGH", "URGENT"]).default("NORMAL"),
  publish: z.boolean().default(true),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "announcements:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  if (body.audience === "DEPARTMENT" && !body.departmentId) throw new ApiError(422, "Select a department for department-wide announcements")
  if (body.departmentId) {
    const dept = await db.department.findFirst({ where: { id: body.departmentId, tenantId: tid } })
    if (!dept) throw new ApiError(422, "Invalid department")
  }
  const ann = await db.announcement.create({
    data: {
      tenantId: tid, title: body.title, body: body.body, audience: body.audience,
      departmentId: body.departmentId || null, priority: body.priority,
      publishedAt: body.publish ? new Date() : null, createdBy: ctx.user.email,
    },
  })
  if (body.publish) {
    await notifyTenantUsers(tid, {
      toRoles: ["OWNER", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD", "PAYROLL_ADMIN", "RECRUITER", "EMPLOYEE"],
      title: `New announcement: ${body.title}`,
      body: body.body.slice(0, 120),
      kind: body.priority === "URGENT" ? "ERROR" : body.priority === "HIGH" ? "WARNING" : "INFO",
    })
  }
  await auditTenant(tid, ctx.user, "announcement.published", { entityType: "Announcement", entityId: ann.id })
  return ok({ ok: true, announcement: ann }, 201)
})
