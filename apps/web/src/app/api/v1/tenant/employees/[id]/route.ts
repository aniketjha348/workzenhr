import { WORKFORCE_VIEW_ROLES, SENSITIVE_EMPLOYEE_ROLES } from "@/lib/roles"
import { readJson, readJsonArray } from "@/lib/server/json"
import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { canManageEmployee, canViewSensitiveEmployee } from "@/lib/server/authorization"
import { localNow } from "@/lib/time-ist"
import { leaveYearFor } from "@/lib/leave-year"

const patchSchema = z.object({
  firstName: z.string().min(1).max(50).optional(),
  lastName: z.string().min(1).max(50).optional(),
  email: z.string().email().optional().nullable(),
  phone: z.string().max(20).optional().nullable(),
  dob: z.string().optional().nullable(),
  gender: z.enum(["MALE", "FEMALE", "OTHER"]).optional().nullable(),
  address: z.string().max(300).optional().nullable(),
  bloodGroup: z.string().max(5).optional().nullable(),
  maritalStatus: z.string().max(20).optional().nullable(),
  departmentId: z.string().optional().nullable(),
  designationId: z.string().optional().nullable(),
  managerId: z.string().optional().nullable(),
  joiningDate: z.string().optional(),
  exitDate: z.string().min(8).optional().nullable(),
  employmentStatus: z.enum(["ACTIVE", "PROBATION", "NOTICE_PERIOD", "EXITED", "TERMINATED"]).optional(),
  employmentType: z.enum(["FULL_TIME", "PART_TIME", "CONTRACT", "INTERN"]).optional(),
  workLocation: z.string().max(60).optional().nullable(),
  shiftId: z.string().optional().nullable(),
  emergencyContact: z.object({ name: z.string().optional(), relation: z.string().optional(), phone: z.string().optional() }).optional(),
  historyEntry: z.object({ title: z.string().min(1).max(80), detail: z.string().max(200).optional() }).optional(),
  // Statutory & payment identifiers
  pan: z.string().regex(/^[A-Z]{5}[0-9]{4}[A-Z]$/, "PAN must be 10 characters (AAAAA9999A)").optional().nullable(),
  uan: z.string().regex(/^[0-9]{12}$/, "UAN must be 12 digits").optional().nullable(),
  pfNumber: z.string().max(30).optional().nullable(),
  esiNumber: z.string().max(20).optional().nullable(),
  bankName: z.string().max(60).optional().nullable(),
  bankAccountNumber: z.string().regex(/^[0-9]{6,20}$/, "Bank account must be 6–20 digits").optional().nullable(),
  bankIfsc: z.string().regex(/^[A-Z]{4}0[A-Z0-9]{6}$/, "IFSC must look like HDFC0001234").optional().nullable(),
  taxRegime: z.enum(["NEW", "OLD"]).optional(),
  ptState: z.string().regex(/^[A-Za-z]{2}$/, "Use the 2-letter state code (e.g. KA)").optional().nullable(),
  tdsDeclarations: z.object({
    section80C: z.number().min(0).max(10_000_000).optional(),
    section80CCD1B: z.number().min(0).max(10_000_000).optional(),
    section80D: z.number().min(0).max(10_000_000).optional(),
    homeLoanInterest: z.number().min(0).max(10_000_000).optional(),
    hraExemption: z.number().min(0).max(10_000_000).optional(),
  }).optional(),
})

async function getTenantEmployee(tid: string, id: string) {
  const emp = await db.employee.findFirst({ where: { id, tenantId: tid, deletedAt: null } })
  if (!emp) throw new ApiError(404, "Employee not found")
  return emp
}

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "employees:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const emp = await getTenantEmployee(tid, id)
  const payrollRole = SENSITIVE_EMPLOYEE_ROLES.has(ctx.user.role)
  if (!payrollRole && !await canManageEmployee(ctx, id)) throw new ApiError(403, "You cannot view this employee record", "NO_PERMISSION")

  const [reports, department, designation, manager, salary, payslips, goals, reviews, leaveRequests] = await Promise.all([
    db.employee.findMany({ where: { tenantId: tid, managerId: id, deletedAt: null }, select: { id: true, firstName: true, lastName: true, employeeCode: true, designation: { select: { title: true } } } }),
    emp.departmentId ? db.department.findFirst({ where: { id: emp.departmentId, tenantId: tid } }) : null,
    emp.designationId ? db.designation.findFirst({ where: { id: emp.designationId, tenantId: tid } }) : null,
    emp.managerId ? db.employee.findFirst({ where: { id: emp.managerId, tenantId: tid }, select: { id: true, firstName: true, lastName: true, employeeCode: true, designation: { select: { title: true } } } }) : null,
    // salary structures are restricted: only payroll roles and owner see amounts
    canSeePayroll(ctx) ? db.salaryStructure.findFirst({ where: { employeeId: id, tenantId: tid, isActive: true }, orderBy: { effectiveFrom: "desc" } }) : null,
    canSeePayroll(ctx) ? db.payslip.findMany({ where: { employeeId: id, tenantId: tid }, orderBy: { generatedAt: "desc" }, take: 6, include: { payrollRun: { select: { period: true, status: true } } } }) : [],
    db.goal.findMany({ where: { employeeId: id, tenantId: tid }, orderBy: { updatedAt: "desc" } }),
    db.performanceReview.findMany({ where: { employeeId: id, tenantId: tid }, orderBy: { createdAt: "desc" } }),
    db.leaveRequest.findMany({ where: { employeeId: id, tenantId: tid }, include: { leaveType: { select: { name: true, code: true } } }, orderBy: { createdAt: "desc" }, take: 8 }),
  ])

  const todayStr = localNow(ctx.tenant.timezone).date
  const [ty, tm, td] = todayStr.split("-").map(Number)
  const thirtyDaysAgo = new Date(Date.UTC(ty, tm - 1, td - 30)).toISOString().slice(0, 10)
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const leaveYear = leaveYearFor(todayStr, readJson<{ fiscalYearStart?: string }>(settingsRow?.data, {}).fiscalYearStart)
  const balances = await db.leaveBalance.findMany({ where: { employeeId: id, tenantId: tid, year: leaveYear }, include: { leaveType: { select: { name: true, code: true } } } })
  const attStats = await db.attendanceRecord.groupBy({ by: ["status"], where: { tenantId: tid, employeeId: id, date: { gte: thirtyDaysAgo } }, _count: { _all: true } })

  const sensitive = canViewSensitiveEmployee(ctx)
  const workforceDetail = WORKFORCE_VIEW_ROLES.has(ctx.user.role)
  return ok({
    employee: {
      ...emp,
      emergencyContact: sensitive ? readJson<Record<string, unknown> | null>(emp.emergencyContact, null) : null,
      assets: sensitive ? readJsonArray<Record<string, unknown>>(emp.assets) : [],
      bankAccountNumber: sensitive ? emp.bankAccountNumber : null,
      bankIfsc: sensitive ? emp.bankIfsc : null,
      bankName: sensitive ? emp.bankName : null,
      pan: sensitive ? emp.pan : null,
      uan: sensitive ? emp.uan : null,
      pfNumber: sensitive ? emp.pfNumber : null,
      esiNumber: sensitive ? emp.esiNumber : null,
      tdsDeclarations: sensitive ? readJson<Record<string, unknown> | null>(emp.tdsDeclarations, null) : null,
    },
    department, designation, manager, reports,
    salary: salary ? { ...salary, components: readJsonArray<Record<string, unknown>>(salary.components) } : null,
    payslips, goals: workforceDetail ? goals : [], reviews: workforceDetail ? reviews : [], leaveRequests: workforceDetail ? leaveRequests : [],
    balances: workforceDetail ? balances : [], attStats: workforceDetail ? attStats.map((a) => ({ status: a.status, count: a._count._all })) : [],
  })
})

function canSeePayroll(ctx: { user: { role: string } }): boolean {
  return SENSITIVE_EMPLOYEE_ROLES.has(ctx.user.role)
}

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "employees:write")
  const { id } = await params
  const tid = ctx.tenant.id
  const emp = await getTenantEmployee(tid, id)
  const body = await parseBody(req, patchSchema)

  for (const [field, model] of [["departmentId", db.department], ["designationId", db.designation], ["managerId", db.employee], ["shiftId", db.shift]] as const) {
    const v = body[field]
    if (v) {
      const rec = await (model as { findFirst: (a: unknown) => Promise<unknown> }).findFirst({ where: { id: v, tenantId: tid } })
      if (!rec) throw new ApiError(422, `Invalid reference: ${field}`)
    }
  }
  if (body.managerId === id) throw new ApiError(422, "An employee cannot be their own manager")
  if (body.email) {
    const dupe = await db.employee.findFirst({ where: { tenantId: tid, email: body.email, deletedAt: null, NOT: { id } } })
    if (dupe) throw new ApiError(409, "Another employee already uses this email")
  }
  const joiningDate = body.joiningDate ?? emp.joiningDate
  const exitDate = body.exitDate === undefined ? emp.exitDate : body.exitDate
  if (exitDate && exitDate < joiningDate) throw new ApiError(422, "Exit date cannot be before the joining date")

  const { historyEntry, tdsDeclarations, ...rest } = body
  const history = readJsonArray<Record<string, unknown>>(emp.assets)
  if (historyEntry) history.push({ date: new Date().toISOString(), title: historyEntry.title, detail: historyEntry.detail || `Updated by ${ctx.user.name}` })

  await db.employee.update({
    where: { id },
    data: {
      ...rest,
      ...(body.pan !== undefined ? { pan: body.pan ? body.pan.toUpperCase() : null } : {}),
      ...(body.bankIfsc !== undefined ? { bankIfsc: body.bankIfsc ? body.bankIfsc.toUpperCase() : null } : {}),
      ...(body.ptState !== undefined ? { ptState: body.ptState ? body.ptState.toUpperCase() : null } : {}),
      ...(body.tdsDeclarations !== undefined ? { tdsDeclarations: JSON.stringify(body.tdsDeclarations) } : {}),
      emergencyContact: body.emergencyContact ? JSON.stringify(body.emergencyContact) : undefined,
      assets: JSON.stringify(history),
    },
  })
  await auditTenant(tid, ctx.user, "employee.updated", { entityType: "Employee", entityId: id, meta: { code: emp.employeeCode } })
  return ok({ ok: true })
})

export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "employees:delete")
  const { id } = await params
  const tid = ctx.tenant.id
  const emp = await getTenantEmployee(tid, id)
  const body = await req.json().catch(() => undefined) as { exitDate?: string; lastWorkingDay?: string } | undefined
  const hasReports = await db.employee.count({ where: { tenantId: tid, managerId: id, deletedAt: null } })
  if (hasReports > 0) throw new ApiError(409, "Reassign this employee's direct reports before deleting")
  // The last working day is required by payroll proration — default to today.
  const exitDate = body?.exitDate || body?.lastWorkingDay || localNow(ctx.tenant.timezone).date
  if (exitDate < emp.joiningDate) throw new ApiError(422, "Exit date cannot be before the joining date")
  await db.$transaction(async (tx) => {
    await tx.employee.update({ where: { id }, data: { deletedAt: new Date(), employmentStatus: "EXITED", exitDate } })
    await tx.tenantUser.updateMany({ where: { employeeId: id, tenantId: tid }, data: { status: "SUSPENDED" } })
  })
  await auditTenant(tid, ctx.user, "employee.deleted", { entityType: "Employee", entityId: id, meta: { code: emp.employeeCode, exitDate } })
  return ok({ ok: true, message: `${emp.firstName} ${emp.lastName} marked as exited with last working day ${exitDate}.` })
})
