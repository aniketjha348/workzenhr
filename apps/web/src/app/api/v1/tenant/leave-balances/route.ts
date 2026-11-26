import { readJson } from "@/lib/server/json"
import { db } from "@/lib/db"
import { ApiError, ok, requireTenant, route } from "@/lib/server/api"
import { employeeScope } from "@/lib/server/authorization"
import { leaveYearFor } from "@/lib/leave-year"
import { localNow } from "@/lib/time-ist"

import { LEAVE_ADMIN_ROLES } from "@/lib/roles"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "leave:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = settingsRow ? readJson<{ fiscalYearStart?: string }>(settingsRow?.data, {}) : null
  const rawYear = url.searchParams.get("year")
  const year = rawYear ? Number(rawYear) : leaveYearFor(localNow(ctx.tenant.timezone).date, settings?.fiscalYearStart)
  if (!Number.isInteger(year) || year < 2000 || year > 2100) {
    throw new ApiError(422, "Invalid year parameter")
  }
  const employeeId = url.searchParams.get("employeeId") || ""
  const allowedIds = await employeeScope(ctx, LEAVE_ADMIN_ROLES)
  if (allowedIds !== null) {
    if (employeeId && !allowedIds.includes(employeeId)) {
      throw new ApiError(403, "You do not have access to this employee's leave balances")
    }
  }

  const balances = await db.leaveBalance.findMany({
    where: {
      tenantId: tid, year,
      ...(employeeId
        ? { employeeId }
        : allowedIds !== null
          ? { employeeId: { in: allowedIds } }
          : {}),
    },
    include: {
      employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true } },
      leaveType: { select: { id: true, name: true, code: true, paid: true } },
    },
    orderBy: [{ employeeId: "asc" }],
  })
  // employees without seeded balances: derive entitlements from leave types
  const types = await db.leaveType.findMany({ where: { tenantId: tid, annualDays: { gt: 0 } } })
  return ok({ year, balances, leaveTypes: types })
})
