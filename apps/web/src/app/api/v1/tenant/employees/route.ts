import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, pageParams, enumParam } from "@/lib/server/api"
import { canViewSensitiveEmployee } from "@/lib/server/authorization"

const createSchema = z.object({
  firstName: z.string().min(1).max(50),
  lastName: z.string().min(1).max(50),
  email: z.string().email("Valid work email required"),
  phone: z.string().max(20).optional().nullable(),
  dob: z.string().optional().nullable(),
  gender: z.enum(["MALE", "FEMALE", "OTHER"]).optional().nullable(),
  address: z.string().max(300).optional().nullable(),
  bloodGroup: z.string().max(5).optional().nullable(),
  maritalStatus: z.string().max(20).optional().nullable(),
  departmentId: z.string().optional().nullable(),
  designationId: z.string().optional().nullable(),
  managerId: z.string().optional().nullable(),
  joiningDate: z.string().min(8, "Joining date required"),
  employmentStatus: z.enum(["ACTIVE", "PROBATION", "NOTICE_PERIOD", "EXITED", "TERMINATED"]).default("ACTIVE"),
  employmentType: z.enum(["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"]).default("FULL_TIME"),
  workLocation: z.string().max(60).optional().nullable(),
  emergencyContact: z.object({ name: z.string().optional(), relation: z.string().optional(), phone: z.string().optional() }).optional(),
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "employees:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const q = url.searchParams.get("q") || ""
  const dept = url.searchParams.get("departmentId") || ""
  const status = enumParam(url.searchParams.get("employmentStatus"), ["ACTIVE", "PROBATION", "NOTICE_PERIOD", "EXITED", "TERMINATED"] as const, "employmentStatus")

  const where = {
    tenantId: tid, deletedAt: null,
    ...(q ? { OR: [{ firstName: { contains: q } }, { lastName: { contains: q } }, { email: { contains: q } }, { employeeCode: { contains: q } }] } : {}),
    ...(dept ? { departmentId: dept } : {}),
    ...(status ? { employmentStatus: status } : {}),
  }
  const [total, employees] = await Promise.all([
    db.employee.count({ where }),
    db.employee.findMany({
      where, orderBy: { createdAt: "desc" }, skip, take,
      include: { department: { select: { id: true, name: true } }, designation: { select: { id: true, title: true } }, manager: { select: { id: true, firstName: true, lastName: true } } },
    }),
  ])
  const [depts, desigs] = await Promise.all([
    db.department.findMany({ where: { tenantId: tid }, orderBy: { name: "asc" } }),
    db.designation.findMany({ where: { tenantId: tid }, orderBy: { level: "desc" } }),
  ])
  const sensitive = canViewSensitiveEmployee(ctx)
  return ok({
    total, page, pageSize,
    employees: employees.map((e) => ({ ...e, emergencyContact: sensitive && e.emergencyContact ? JSON.parse(e.emergencyContact) : null, assets: sensitive && e.assets ? JSON.parse(e.assets) : [] })),
    departments: depts, designations: desigs,
  })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "employees:write")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  // Subscription Plan Employee Limit Gate
  const tenant = await platformDb.tenant.findUnique({
    where: { id: tid },
    include: { subscription: { include: { plan: true } } },
  })
  const plan = tenant?.subscription?.plan
  if (plan && plan.maxEmployees > 0) {
    const activeCount = await db.employee.count({ where: { tenantId: tid, deletedAt: null } })
    if (activeCount >= plan.maxEmployees) {
      throw new ApiError(
        409,
        `Your organization has reached the limit of ${plan.maxEmployees} employees on the ${plan.name} plan. Please upgrade your subscription to add more employees.`,
        "PLAN_LIMIT_EXCEEDED"
      )
    }
  }

  // unique email within tenant (employee emails are used for payslips, login invites)
  if (body.email) {
    const dupe = await db.employee.findFirst({ where: { tenantId: tid, email: body.email, deletedAt: null } })
    if (dupe) throw new ApiError(409, "An employee with this email already exists in your organization")
  }

  // tenant-scoped employee code generation: {PREFIX}-E{seq}
  const settings = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const sData = settings ? JSON.parse(settings.data) as Record<string, unknown> : {}
  const prefix = (sData.employeeCodePrefix as string) || ctx.tenant.slug.toUpperCase().slice(0, 5).replace(/-/g, "")
  const count = await db.employee.count({ where: { tenantId: tid } })
  const employeeCode = `${prefix}-E${String(count + 1).padStart(3, "0")}`

  // guard: referenced org records must belong to this tenant
  for (const [field, model] of [["departmentId", db.department], ["designationId", db.designation], ["managerId", db.employee]] as const) {
    const v = body[field]
    if (v) {
      const rec = await (model as { findFirst: (a: unknown) => Promise<unknown> }).findFirst({ where: { id: v, tenantId: tid } })
      if (!rec) throw new ApiError(422, `Invalid reference: ${field}`)
    }
  }

  const employee = await db.employee.create({
    data: {
      tenantId: tid, employeeCode,
      firstName: body.firstName, lastName: body.lastName, email: body.email.toLowerCase(),
      phone: body.phone || null, dob: body.dob || null, gender: body.gender || null,
      address: body.address || null, bloodGroup: body.bloodGroup || null, maritalStatus: body.maritalStatus || null,
      departmentId: body.departmentId || null, designationId: body.designationId || null, managerId: body.managerId || null,
      joiningDate: body.joiningDate, employmentStatus: body.employmentStatus, employmentType: body.employmentType,
      workLocation: body.workLocation || null,
      emergencyContact: JSON.stringify(body.emergencyContact || {}),
      assets: JSON.stringify([{ date: new Date().toISOString(), title: "Employee record created", detail: `Added by ${ctx.user.name}` }]),
    },
  })
  await auditTenant(tid, ctx.user, "employee.created", { entityType: "Employee", entityId: employee.id, meta: { employeeCode, name: `${body.firstName} ${body.lastName}` } })
  return ok({ ok: true, employee }, 201)
})
