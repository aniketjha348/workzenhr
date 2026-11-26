import { readJson } from "@/lib/server/json"
import { z } from "zod"
import { db } from "@/lib/db"
import { ApiError, ok, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { leaveYearFor, leaveYearRange, computeCarryForward } from "@/lib/leave-year"
import { localNow } from "@/lib/time-ist"

import { LEAVE_ADMIN_ROLES } from "@/lib/roles"

const schema = z.object({
  /** The leave year to carry balances INTO (defaults to the current one). */
  year: z.number().int().optional(),
})

/**
 * Carry unused leave from the previous leave year into the target year.
 * Idempotent: the carried amount is always recomputed from the previous
 * year's row (entitled + carriedOver + adjustment − used), clamped to the
 * leave type's carryForwardCap. Only leave types with a cap > 0 carry.
 */
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "leave:manage")
  if (!LEAVE_ADMIN_ROLES.has(ctx.user.role)) {
    throw new ApiError(403, "Only HR and owners can process carry-forward", "NO_PERMISSION")
  }
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)

  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = settingsRow ? readJson<{ fiscalYearStart?: string }>(settingsRow?.data, {}) : null
  const year = body.year ?? leaveYearFor(localNow(ctx.tenant.timezone).date, settings?.fiscalYearStart)
  if (!Number.isInteger(year) || year < 2000 || year > 2100) throw new ApiError(422, "Invalid year parameter")

  const prevYear = year - 1
  const types = await db.leaveType.findMany({ where: { tenantId: tid, carryForwardCap: { gt: 0 } } })
  if (types.length === 0) {
    return ok({ ok: true, year, carried: 0, message: "No leave types allow carry-forward (all caps are 0)." })
  }

  const employees = await db.employee.findMany({ where: { tenantId: tid, deletedAt: null }, select: { id: true } })
  const prevBalances = await db.leaveBalance.findMany({
    where: { tenantId: tid, year: prevYear, leaveTypeId: { in: types.map((t) => t.id) } },
  })
  const prevMap = new Map(prevBalances.map((b) => [`${b.employeeId}:${b.leaveTypeId}`, b]))

  let carried = 0
  for (const employee of employees) {
    for (const type of types) {
      const prev = prevMap.get(`${employee.id}:${type.id}`)
      if (!prev) continue // nothing accrued in the previous year
      const amount = computeCarryForward(prev, type.carryForwardCap)
      await db.leaveBalance.upsert({
        where: { tenantId_employeeId_leaveTypeId_year: { tenantId: tid, employeeId: employee.id, leaveTypeId: type.id, year } },
        create: { tenantId: tid, employeeId: employee.id, leaveTypeId: type.id, year, entitled: 0, carriedOver: amount },
        update: { carriedOver: amount },
      })
      carried += amount
    }
  }

  const { start, end } = leaveYearRange(year, settings?.fiscalYearStart)
  await auditTenant(tid, ctx.user, "leave.carried_forward", {
    meta: { fromYear: prevYear, toYear: year, window: `${start}..${end}`, employees: employees.length, totalDays: carried },
  })
  return ok({ ok: true, year, fromYear: prevYear, carried, message: `Carried ${carried} day(s) from ${prevYear} into ${year}.` })
})
