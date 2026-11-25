import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, pageParams, enumParam } from "@/lib/server/api"

const schema = z.object({
  title: z.string().min(2).max(80),
  departmentId: z.string().optional().nullable(),
  location: z.string().max(60).optional().nullable(),
  employmentType: z.enum(["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"]).default("FULL_TIME"),
  openings: z.number().int().min(1).max(50).default(1),
  minSalary: z.number().int().min(0).optional().nullable(),
  maxSalary: z.number().int().min(0).optional().nullable(),
  description: z.string().max(2000).optional().nullable(),
  hiringManagerId: z.string().optional().nullable(),
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["OPEN", "ON_HOLD", "CLOSED"] as const, "status")
  const where = { tenantId: tid, ...(status ? { status } : {}) }
  const [total, jobs, depts, employees] = await Promise.all([
    db.jobOpening.count({ where }),
    db.jobOpening.findMany({ where, orderBy: { createdAt: "desc" }, skip, take }),
    db.department.findMany({ where: { tenantId: tid }, select: { id: true, name: true } }),
    db.employee.findMany({ where: { tenantId: tid }, select: { id: true, firstName: true, lastName: true } }),
  ])
  const deptMap = new Map(depts.map((d) => [d.id, d.name]))
  const empMap = new Map(employees.map((e) => [e.id, `${e.firstName} ${e.lastName}`]))
  const appsByJob = await db.application.groupBy({ by: ["jobOpeningId"], where: { tenantId: tid }, _count: { _all: true } })

  return ok({
    total, page, pageSize,
    jobs: jobs.map((j) => ({
      ...j,
      department: j.departmentId ? { name: deptMap.get(j.departmentId) || null } : null,
      hiringManager: j.hiringManagerId ? { firstName: (empMap.get(j.hiringManagerId) || "—").split(" ")[0], lastName: (empMap.get(j.hiringManagerId) || "—").split(" ").slice(1).join(" ") } : null,
      _count: { applications: appsByJob.find((a) => a.jobOpeningId === j.id)?._count._all || 0 },
    })),
  })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "recruitment:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)
  if (body.minSalary && body.maxSalary && body.minSalary > body.maxSalary) throw new ApiError(422, "Minimum salary cannot exceed maximum")
  if (body.departmentId) {
    const dept = await db.department.findFirst({ where: { id: body.departmentId, tenantId: tid } })
    if (!dept) throw new ApiError(422, "Department not found in this workspace")
  }
  if (body.hiringManagerId) {
    const mgr = await db.employee.findFirst({ where: { id: body.hiringManagerId, tenantId: tid, deletedAt: null } })
    if (!mgr) throw new ApiError(422, "Hiring manager not found in this workspace")
  }
  const job = await db.jobOpening.create({ data: { tenantId: tid, ...body } })
  await auditTenant(tid, ctx.user, "job_opening.created", { entityType: "JobOpening", entityId: job.id, meta: { title: job.title } })
  return ok({ ok: true, job }, 201)
})
