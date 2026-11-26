import { readJson, readJsonArray } from "@/lib/server/json"
import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, pageParams, enumParam } from "@/lib/server/api"
import { canViewSensitiveEmployee } from "@/lib/server/authorization"

const statutoryFields = {
  pan: z.string().regex(/^[A-Z]{5}[0-9]{4}[A-Z]$/, "PAN must be 10 characters (AAAAA9999A)").optional().nullable(),
  uan: z.string().regex(/^[0-9]{12}$/, "UAN must be 12 digits").optional().nullable(),
  pfNumber: z.string().max(30).optional().nullable(),
  esiNumber: z.string().max(20).optional().nullable(),
  bankName: z.string().max(60).optional().nullable(),
  bankAccountNumber: z.string().regex(/^[0-9]{6,20}$/, "Bank account must be 6–20 digits").optional().nullable(),
  bankIfsc: z.string().regex(/^[A-Z]{4}0[A-Z0-9]{6}$/, "IFSC must look like HDFC0001234").optional().nullable(),
  // No Zod default: the Prisma schema is the single source of these values,
  // so a change cannot be honoured by one layer and ignored by another.
  taxRegime: z.enum(["NEW", "OLD"]).optional(),
  ptState: z.string().regex(/^[A-Za-z]{2}$/, "Use the 2-letter state code (e.g. KA)").optional().nullable(),
}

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
  exitDate: z.string().min(8).optional().nullable(),
  employmentStatus: z.enum(["ACTIVE", "PROBATION", "NOTICE_PERIOD", "EXITED", "TERMINATED"]).optional(),
  employmentType: z.enum(["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"]).optional(),
  workLocation: z.string().max(60).optional().nullable(),
  shiftId: z.string().optional().nullable(),
  emergencyContact: z.object({ name: z.string().optional(), relation: z.string().optional(), phone: z.string().optional() }).optional(),
  ...statutoryFields,
})

/** Highest existing numeric suffix for the tenant's code prefix. */
async function nextEmployeeCode(tenantId: string, prefix: string): Promise<string> {
  const rows = await db.employee.findMany({
    where: { tenantId, employeeCode: { startsWith: `${prefix}-E` } },
    select: { employeeCode: true },
  })
  let max = 0
  for (const row of rows) {
    const parsed = Number.parseInt(row.employeeCode.slice(prefix.length + 2), 10)
    if (Number.isFinite(parsed) && parsed > max) max = parsed
  }
  return `${prefix}-E${String(max + 1).padStart(3, "0")}`
}

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "employees:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const q = url.searchParams.get("q") || ""
  const dept = url.searchParams.get("departmentId") || ""
  const status = enumParam(url.searchParams.get("employmentStatus"), ["ACTIVE", "PROBATION", "NOTICE_PERIOD", "EXITED", "TERMINATED"] as const, "employmentStatus")
  // Server-side ordering so the directory never sorts only the page it holds.
  const dir: "asc" | "desc" = url.searchParams.get("dir") === "asc" ? "asc" : "desc"
  const sort = url.searchParams.get("sort") || "created"
  const orderBy =
    sort === "name" ? [{ firstName: dir }, { lastName: dir }]
    : sort === "code" ? { employeeCode: dir }
    : sort === "joined" ? { joiningDate: dir }
    : sort === "status" ? { employmentStatus: dir }
    : { createdAt: "desc" as const }

  const where = {
    tenantId: tid, deletedAt: null,
    ...(q ? { OR: [{ firstName: { contains: q } }, { lastName: { contains: q } }, { email: { contains: q } }, { employeeCode: { contains: q } }] } : {}),
    ...(dept ? { departmentId: dept } : {}),
    ...(status ? { employmentStatus: status } : {}),
  }
  const [total, employees, activeCount, probationCount] = await Promise.all([
    db.employee.count({ where }),
    db.employee.findMany({
      where, orderBy, skip, take,
      include: { department: { select: { id: true, name: true } }, designation: { select: { id: true, title: true } }, manager: { select: { id: true, firstName: true, lastName: true } }, shift: { select: { id: true, name: true, startTime: true, endTime: true } } },
    }),
    db.employee.count({ where: { tenantId: tid, deletedAt: null, employmentStatus: "ACTIVE" } }),
    db.employee.count({ where: { tenantId: tid, deletedAt: null, employmentStatus: "PROBATION" } }),
  ])
  const [depts, desigs] = await Promise.all([
    db.department.findMany({ where: { tenantId: tid }, orderBy: { name: "asc" } }),
    db.designation.findMany({ where: { tenantId: tid }, orderBy: { level: "desc" } }),
  ])
  const sensitive = canViewSensitiveEmployee(ctx)
  return ok({
    total, page, pageSize,
    statusCounts: { ACTIVE: activeCount, PROBATION: probationCount },
    employees: employees.map((e) => ({
      ...e,
      emergencyContact: sensitive ? readJson<Record<string, unknown> | null>(e.emergencyContact, null) : null,
      assets: sensitive ? readJsonArray<Record<string, unknown>>(e.assets) : [],
      // Bank account / PAN / UAN are payroll-identifying data.
      bankAccountNumber: sensitive ? e.bankAccountNumber : null,
      bankIfsc: sensitive ? e.bankIfsc : null,
      bankName: sensitive ? e.bankName : null,
      pan: sensitive ? e.pan : null,
      uan: sensitive ? e.uan : null,
      pfNumber: sensitive ? e.pfNumber : null,
      esiNumber: sensitive ? e.esiNumber : null,
      // Tax declarations are payroll data: never echo them as a raw JSON string.
      tdsDeclarations: sensitive ? readJson<Record<string, unknown> | null>(e.tdsDeclarations, null) : null,
    })),
    departments: depts, designations: desigs,
  })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "employees:write")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  // Subscription plan employee limit — billable (currently employed) seats only.
  const tenant = await platformDb.tenant.findUnique({
    where: { id: tid },
    include: { subscription: { include: { plan: true } } },
  })
  const plan = tenant?.subscription?.plan
  if (plan && plan.maxEmployees > 0) {
    const activeCount = await db.employee.count({
      where: { tenantId: tid, deletedAt: null, employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] } },
    })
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
  if (body.exitDate && body.exitDate < body.joiningDate) {
    throw new ApiError(422, "Exit date cannot be before the joining date")
  }

  // tenant-scoped employee code generation: {PREFIX}-E{seq}
  const settings = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const sData = readJson<Record<string, unknown>>(settings?.data, {})
  const prefix = (sData.employeeCodePrefix as string) || ctx.tenant.slug.toUpperCase().slice(0, 5).replace(/-/g, "")

  // guard: referenced org records must belong to this tenant
  for (const [field, model] of [["departmentId", db.department], ["designationId", db.designation], ["managerId", db.employee]] as const) {
    const v = body[field]
    if (v) {
      const rec = await (model as { findFirst: (a: unknown) => Promise<unknown> }).findFirst({ where: { id: v, tenantId: tid } })
      if (!rec) throw new ApiError(422, `Invalid reference: ${field}`)
    }
  }

  const data = {
    tenantId: tid,
    firstName: body.firstName, lastName: body.lastName, email: body.email.toLowerCase(),
    phone: body.phone || null, dob: body.dob || null, gender: body.gender || null,
    address: body.address || null, bloodGroup: body.bloodGroup || null, maritalStatus: body.maritalStatus || null,
    departmentId: body.departmentId || null, designationId: body.designationId || null, managerId: body.managerId || null,
    joiningDate: body.joiningDate,
    exitDate: body.exitDate || null,
    employmentStatus: body.employmentStatus, employmentType: body.employmentType,
    workLocation: body.workLocation || null,
    shiftId: body.shiftId || null,
    pan: body.pan ? body.pan.toUpperCase() : null,
    uan: body.uan || null,
    pfNumber: body.pfNumber || null,
    esiNumber: body.esiNumber || null,
    bankName: body.bankName || null,
    bankAccountNumber: body.bankAccountNumber || null,
    bankIfsc: body.bankIfsc ? body.bankIfsc.toUpperCase() : null,
    taxRegime: body.taxRegime,
    ptState: body.ptState ? body.ptState.toUpperCase() : null,
    emergencyContact: JSON.stringify(body.emergencyContact || {}),
    assets: JSON.stringify([{ date: new Date().toISOString(), title: "Employee record created", detail: `Added by ${ctx.user.name}` }]),
  }

  const employee = await (async () => {
    try {
      return await db.employee.create({ data: { ...data, employeeCode: await nextEmployeeCode(tid, prefix) } })
    } catch (error) {
      if ((error as { code?: string }).code !== "P2002") throw error
      // A concurrent create took the code; retry once with a fresh sequence.
      return db.employee.create({ data: { ...data, employeeCode: await nextEmployeeCode(tid, prefix) } })
    }
  })()
  await auditTenant(tid, ctx.user, "employee.created", { entityType: "Employee", entityId: employee.id, meta: { employeeCode: employee.employeeCode, name: `${body.firstName} ${body.lastName}` } })
  return ok({ ok: true, employee }, 201)
})
