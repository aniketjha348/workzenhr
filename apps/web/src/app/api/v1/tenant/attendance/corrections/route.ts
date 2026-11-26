import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, pageParams, enumParam } from "@/lib/server/api"
import {employeeScope, canManageEmployee, employeeScopeWhere} from "@/lib/server/authorization"
import { ORG_ATTENDANCE_ROLES } from "@/lib/roles"
import { isoDateSchema } from "@/lib/payroll-engine/validation"

const STATUSES = ["PRESENT", "HALF_DAY", "LATE", "ABSENT"] as const

const createSchema = z.object({
  date: isoDateSchema,
  requestedStatus: z.enum(STATUSES),
  requestedCheckIn: z.string().regex(/^([01]\d|2[0-3]):[0-5]\d$/, "Use HH:MM").optional().nullable(),
  requestedCheckOut: z.string().regex(/^([01]\d|2[0-3]):[0-5]\d$/, "Use HH:MM").optional().nullable(),
  reason: z.string().min(5).max(300),
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["PENDING", "APPROVED", "REJECTED"] as const, "status")
  const mine = url.searchParams.get("mine") === "1"

  // Employees see their own requests; managers/HR see their scope (null = all).
  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
  const employeeId = url.searchParams.get("employeeId") || ""
  const requestedEmployeeId = mine || isEmployeeOnly ? ctx.user.employeeId || "none" : employeeId
  if (scope && requestedEmployeeId && !scope.includes(requestedEmployeeId)) {
    throw new ApiError(403, "You cannot view corrections for this employee", "NO_PERMISSION")
  }

  const where = {
    tenantId: tid,
    ...employeeScopeWhere(scope),
    ...(requestedEmployeeId ? { employeeId: requestedEmployeeId } : {}),
    ...(status ? { status } : {}),
  }
  const [total, corrections, pendingCount] = await Promise.all([
    db.attendanceCorrection.count({ where }),
    db.attendanceCorrection.findMany({
      where,
      orderBy: { createdAt: "desc" },
      skip, take,
      include: { employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } } } },
    }),
    db.attendanceCorrection.count({ where: { tenantId: tid, status: "PENDING", ...employeeScopeWhere(scope) } }),
  ])
  return ok({ total, page, pageSize, corrections, pendingCount, isEmployeeScope: isEmployeeOnly || mine })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  if (!ctx.user.employeeId) throw new ApiError(422, "Your account is not linked to an employee profile", "NO_EMPLOYEE_PROFILE")
  const body = await parseBody(req, createSchema)

  // Only the employee themself files here; HR can fix records directly.
  if (body.requestedCheckIn && body.requestedCheckOut && body.requestedCheckOut <= body.requestedCheckIn) {
    throw new ApiError(422, "Check-out time must be after check-in time")
  }
  const existing = await db.attendanceCorrection.findFirst({
    where: { tenantId: tid, employeeId: ctx.user.employeeId, date: body.date, status: "PENDING" },
    select: { id: true },
  })
  if (existing) throw new ApiError(409, "You already have a pending correction for this date", "CORRECTION_PENDING")

  const correction = await db.attendanceCorrection.create({
    data: {
      tenantId: tid,
      employeeId: ctx.user.employeeId,
      date: body.date,
      requestedStatus: body.requestedStatus,
      requestedCheckIn: body.requestedCheckIn || null,
      requestedCheckOut: body.requestedCheckOut || null,
      reason: body.reason,
      requestedBy: ctx.user.email,
    },
  })
  await auditTenant(tid, ctx.user, "attendance.correction_requested", {
    entityType: "AttendanceCorrection",
    entityId: correction.id,
    meta: { date: body.date, status: body.requestedStatus, reason: body.reason },
  })
  return ok({ ok: true, correction, message: "Correction request submitted — your manager or HR will review it." }, 201)
})

/** Shared helper for the decision route. */
export { canManageEmployee, STATUSES }
