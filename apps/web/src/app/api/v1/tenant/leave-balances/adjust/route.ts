import { readJson } from "@/lib/server/json"
import { z } from "zod"
import { db } from "@/lib/db"
import { ApiError, ok, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { leaveYearFor } from "@/lib/leave-year"
import { localNow } from "@/lib/time-ist"

import { LEAVE_ADMIN_ROLES } from "@/lib/roles"

const schema = z.object({
  employeeId: z.string().min(1),
  leaveTypeId: z.string().min(1),
  year: z.number().int().optional(),
  /** Absolute adjustment in days for the year. Negative = encashment/days paid out. */
  adjustment: z.number().min(-365).max(365),
  reason: z.string().min(3).max(200),
})

/**
 * HR correction on a leave balance: add lost days, correct seeding mistakes,
 * or record encashment (negative adjustment). The reason is mandatory and
 * lands in the tenant audit log alongside the actor.
 */
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "leave:manage")
  if (!LEAVE_ADMIN_ROLES.has(ctx.user.role)) {
    throw new ApiError(403, "Only HR and owners can adjust leave balances", "NO_PERMISSION")
  }
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)

  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = settingsRow ? readJson<{ fiscalYearStart?: string }>(settingsRow?.data, {}) : null
  const year = body.year ?? leaveYearFor(localNow(ctx.tenant.timezone).date, settings?.fiscalYearStart)
  if (!Number.isInteger(year) || year < 2000 || year > 2100) throw new ApiError(422, "Invalid year parameter")

  const [employee, leaveType] = await Promise.all([
    db.employee.findFirst({ where: { id: body.employeeId, tenantId: tid, deletedAt: null }, select: { id: true, employeeCode: true, firstName: true, lastName: true } }),
    db.leaveType.findFirst({ where: { id: body.leaveTypeId, tenantId: tid }, select: { id: true, name: true } }),
  ])
  if (!employee) throw new ApiError(404, "Employee not found in this workspace")
  if (!leaveType) throw new ApiError(404, "Leave type not found")

  const balance = await db.leaveBalance.upsert({
    where: { tenantId_employeeId_leaveTypeId_year: { tenantId: tid, employeeId: employee.id, leaveTypeId: leaveType.id, year } },
    create: { tenantId: tid, employeeId: employee.id, leaveTypeId: leaveType.id, year, adjustment: body.adjustment },
    update: { adjustment: body.adjustment },
  })

  await auditTenant(tid, ctx.user, "leave.balance_adjusted", {
    entityType: "LeaveBalance",
    entityId: balance.id,
    meta: { employee: employee.employeeCode, leaveType: leaveType.name, year, adjustment: body.adjustment, reason: body.reason },
  })
  return ok({ ok: true, balance, message: `Adjustment of ${body.adjustment} day(s) recorded for ${employee.firstName} ${employee.lastName} (${leaveType.name}, ${year}).` })
})
