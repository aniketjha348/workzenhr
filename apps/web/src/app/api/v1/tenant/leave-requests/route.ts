import { z } from "zod"
import { db } from "@/lib/db"
import { isoDateSchema } from "@/lib/payroll-engine/validation"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, pageParams, notifyTenantUsers, enumParam } from "@/lib/server/api"
import { employeeScope } from "@/lib/server/authorization"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "leave:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["PENDING", "APPROVED", "REJECTED", "CANCELLED"] as const, "status")
  const mine = url.searchParams.get("mine") === "1"
  const employeeId = url.searchParams.get("employeeId") || ""

  // employees only ever see their own requests
  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const scope = await employeeScope(ctx, new Set(["OWNER", "HR_ADMIN", "HR_MANAGER"]))
  const requestedEmployeeId = mine || isEmployeeOnly ? ctx.user.employeeId || "none" : employeeId
  if (scope && requestedEmployeeId && !scope.includes(requestedEmployeeId)) {
    throw new ApiError(403, "You cannot view leave requests for this employee", "NO_PERMISSION")
  }
  const where = {
    tenantId: tid,
    ...(scope ? { employeeId: { in: scope } } : {}),
    ...(status ? { status } : {}),
    ...(requestedEmployeeId ? { AND: [{ employeeId: requestedEmployeeId }] } : {}),
  }
  const [total, requests] = await Promise.all([
    db.leaveRequest.count({ where }),
    db.leaveRequest.findMany({
      where, orderBy: { createdAt: "desc" }, skip, take,
      include: {
        employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } } },
        leaveType: { select: { id: true, name: true, code: true, paid: true } },
      },
    }),
  ])
  return ok({ total, page, pageSize, requests, isEmployeeScope: isEmployeeOnly || mine })
})

const createSchema = z.object({
  employeeId: z.string().optional(), // HR may file on behalf of an employee
  leaveTypeId: z.string().min(1),
  startDate: isoDateSchema,
  endDate: isoDateSchema,
  reason: z.string().max(300).optional().nullable(),
  halfDay: z.boolean().default(false),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "leave:request")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  // employee scope: always self. HR+ may file for others.
  let employeeId = ctx.user.employeeId
  if (body.employeeId && ctx.user.role !== "EMPLOYEE") employeeId = body.employeeId
  if (!employeeId) throw new ApiError(422, "Your account is not linked to an employee profile", "NO_EMPLOYEE_PROFILE")

  const employee = await db.employee.findFirst({ where: { id: employeeId, tenantId: tid, deletedAt: null } })
  if (!employee) throw new ApiError(404, "Employee not found in this workspace")
  const lt = await db.leaveType.findFirst({ where: { id: body.leaveTypeId, tenantId: tid } })
  if (!lt) throw new ApiError(404, "Leave type not found")

  if (body.endDate < body.startDate) throw new ApiError(422, "End date cannot be before start date")
  if (body.halfDay && body.startDate !== body.endDate) {
    throw new ApiError(422, "A half-day leave must start and end on the same date")
  }

  // count calendar days excluding weekends and public holidays
  const start = new Date(body.startDate)
  const end = new Date(body.endDate)
  const holidays = await db.holiday.findMany({ where: { tenantId: tid, date: { gte: body.startDate, lte: body.endDate } } })
  const holidayDates = new Set(holidays.map((h) => h.date))
  let days = body.halfDay ? 0.5 : 0
  for (let dt = new Date(start); dt <= end; dt.setDate(dt.getDate() + 1)) {
    if (dt.getDay() === 0 || dt.getDay() === 6) continue
    const day = dt.toISOString().slice(0, 10)
    if (holidayDates.has(day)) continue
    days += body.halfDay ? 0 : 1
  }
  days = Math.round(days * 2) / 2
  if (days <= 0) throw new ApiError(422, "Selected range contains no working days")

  // balance check for paid types
  const year = start.getFullYear()
  const balance = await db.leaveBalance.findFirst({ where: { tenantId: tid, employeeId, leaveTypeId: lt.id, year } })
  const used = balance?.used || 0
  const entitled = (balance?.entitled || 0) + (balance?.carriedOver || 0)
  if (lt.paid && days > entitled - used) {
    throw new ApiError(409, `Insufficient ${lt.name} balance: ${entitled - used} day(s) remaining, requested ${days}.`)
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
