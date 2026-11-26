import { readJson } from "@/lib/server/json"
import { HR_ROLES } from "@/lib/roles"
import { z } from "zod"
import { db } from "@/lib/db"
import { isoDateSchema } from "@/lib/payroll-engine/validation"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, pageParams, notifyTenantUsers, enumParam } from "@/lib/server/api"
import {employeeScope, canManageEmployee, employeeScopeWhere} from "@/lib/server/authorization"
import { leaveYearFor, proratedEntitlement } from "@/lib/leave-year"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "leave:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["PENDING", "APPROVED", "REJECTED", "CANCELLED"] as const, "status")
  const mine = url.searchParams.get("mine") === "1"
  const employeeId = url.searchParams.get("employeeId") || ""
  const q = (url.searchParams.get("q") || "").trim().slice(0, 80)

  // employees only ever see their own requests
  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const scope = await employeeScope(ctx, HR_ROLES)
  const requestedEmployeeId = mine || isEmployeeOnly ? ctx.user.employeeId || "none" : employeeId
  if (scope && requestedEmployeeId && !scope.includes(requestedEmployeeId)) {
    throw new ApiError(403, "You cannot view leave requests for this employee", "NO_PERMISSION")
  }
  // Status cards reflect the user's scope, not the active filter/search.
  const baseWhere = {
    tenantId: tid,
    ...employeeScopeWhere(scope),
    ...(requestedEmployeeId ? { employeeId: requestedEmployeeId } : {}),
  }
  const where = {
    ...baseWhere,
    ...(status ? { status } : {}),
    ...(q ? { OR: [
      { employee: { firstName: { contains: q } } },
      { employee: { lastName: { contains: q } } },
      { employee: { employeeCode: { contains: q } } },
      { leaveType: { name: { contains: q } } },
      { reason: { contains: q } },
    ] } : {}),
  }
  const [total, requests, counts] = await Promise.all([
    db.leaveRequest.count({ where }),
    db.leaveRequest.findMany({
      where, orderBy: { createdAt: "desc" }, skip, take,
      include: {
        employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } } },
        leaveType: { select: { id: true, name: true, code: true, paid: true } },
      },
    }),
    db.leaveRequest.groupBy({ by: ["status"], where: baseWhere, _count: { _all: true } }),
  ])
  const statusCounts = Object.fromEntries(counts.map((c) => [c.status, c._count._all]))
  return ok({ total, page, pageSize, requests, statusCounts, isEmployeeScope: isEmployeeOnly || mine })
})

const createSchema = z.object({
  employeeId: z.string().optional(), // HR may file on behalf of an employee
  leaveTypeId: z.string().min(1),
  startDate: isoDateSchema,
  endDate: isoDateSchema,
  reason: z.string().max(300).optional().nullable(),
  halfDay: z.boolean().default(false),
})

/** Working days in an inclusive range — weekends and holidays excluded, UTC-safe. */
function countWorkingDays(startISO: string, endISO: string, holidayDates: Set<string>): { days: number; dates: string[] } {
  const [sy, sm, sd] = startISO.split("-").map(Number)
  const [ey, em, ed] = endISO.split("-").map(Number)
  const start = Date.UTC(sy, sm - 1, sd)
  const end = Date.UTC(ey, em - 1, ed)
  let days = 0
  const dates: string[] = []
  for (let ts = start; ts <= end; ts += 86_400_000) {
    const dt = new Date(ts)
    const dow = dt.getUTCDay()
    if (dow === 0 || dow === 6) continue
    const day = dt.toISOString().slice(0, 10)
    if (holidayDates.has(day)) continue
    dates.push(day)
    days += 1
  }
  return { days, dates }
}

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "leave:request")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  // employee scope: always self. Only HR/owners/managers-with-scope may file for others.
  let employeeId = ctx.user.employeeId
  if (body.employeeId && body.employeeId !== employeeId) {
    if (!(await canManageEmployee(ctx, body.employeeId))) {
      throw new ApiError(403, "You can only file leave for yourself or employees you manage", "NO_PERMISSION")
    }
    employeeId = body.employeeId
  }
  if (!employeeId) throw new ApiError(422, "Your account is not linked to an employee profile", "NO_EMPLOYEE_PROFILE")

  const employee = await db.employee.findFirst({ where: { id: employeeId, tenantId: tid, deletedAt: null } })
  if (!employee) throw new ApiError(404, "Employee not found in this workspace")
  const lt = await db.leaveType.findFirst({ where: { id: body.leaveTypeId, tenantId: tid } })
  if (!lt) throw new ApiError(404, "Leave type not found")

  if (body.endDate < body.startDate) throw new ApiError(422, "End date cannot be before start date")
  if (body.halfDay && body.startDate !== body.endDate) {
    throw new ApiError(422, "A half-day leave must start and end on the same date")
  }

  // count working days excluding weekends and public holidays
  const spanDays = Math.round((Date.parse(`${body.endDate}T00:00:00Z`) - Date.parse(`${body.startDate}T00:00:00Z`)) / 86_400_000) + 1
  if (!Number.isFinite(spanDays) || spanDays < 1 || spanDays > 365) {
    throw new ApiError(422, "Leave duration cannot exceed 365 days")
  }
  const holidays = await db.holiday.findMany({ where: { tenantId: tid, date: { gte: body.startDate, lte: body.endDate } } })
  const holidayDates = new Set(holidays.map((h) => h.date))
  const working = countWorkingDays(body.startDate, body.endDate, holidayDates)
  const days = body.halfDay ? 0.5 : working.days
  if (days <= 0 || (!body.halfDay && working.days === 0)) {
    throw new ApiError(422, "Selected range contains no working days")
  }
  if (body.halfDay && working.days === 0) {
    throw new ApiError(422, "The selected date is a weekend or holiday")
  }

  // No overlapping active requests — otherwise the same day is consumed twice.
  const overlap = await db.leaveRequest.findFirst({
    where: {
      tenantId: tid,
      employeeId,
      status: { in: ["PENDING", "APPROVED"] },
      startDate: { lte: body.endDate },
      endDate: { gte: body.startDate },
    },
    select: { id: true, startDate: true, endDate: true, status: true },
  })
  if (overlap) {
    throw new ApiError(
      409,
      `You already have a ${overlap.status.toLowerCase()} leave request covering ${overlap.startDate} to ${overlap.endDate}.`,
      "LEAVE_OVERLAP",
    )
  }

  // Balance check for paid types, against the tenant's leave year.
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = settingsRow ? readJson<{ fiscalYearStart?: string }>(settingsRow?.data, {}) : null
  const year = leaveYearFor(body.startDate, settings?.fiscalYearStart)
  const balance = await db.leaveBalance.findFirst({ where: { tenantId: tid, employeeId, leaveTypeId: lt.id, year } })
  const used = balance?.used || 0
  // New joiners get a prorated entitlement even before a balance row exists.
  const entitled = balance
    ? (balance.entitled || 0) + (balance.carriedOver || 0) + (balance.adjustment || 0)
    : proratedEntitlement(lt.annualDays, employee.joiningDate, year, settings?.fiscalYearStart)
  if (lt.paid && days > entitled - used) {
    throw new ApiError(409, `Insufficient ${lt.name} balance: ${Math.max(0, entitled - used)} day(s) remaining, requested ${days}.`)
  }

  const request = await db.leaveRequest.create({
    data: {
      tenantId: tid, employeeId, leaveTypeId: lt.id,
      startDate: body.startDate, endDate: body.endDate, days,
      reason: body.reason || null, status: "PENDING",
    },
  })
  await auditTenant(tid, ctx.user, "leave.requested", { entityType: "LeaveRequest", entityId: request.id, meta: { employee: employee.employeeCode, days } })
  await notifyTenantUsers(tid, {
    toRoles: ["OWNER", "HR_ADMIN", "HR_MANAGER"],
    title: "Leave request awaiting approval",
    body: `${employee.firstName} ${employee.lastName} applied for ${lt.name} (${days} day(s)).`,
    kind: "WARNING",
    excludeEmail: ctx.user.email,
  })
  return ok({ ok: true, request, message: `Leave request submitted for ${days} day(s).` }, 201)
})
