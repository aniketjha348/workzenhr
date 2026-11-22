import { db } from "@/lib/db"
import { ok, requireTenant, route } from "@/lib/server/api"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "leave:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const year = parseInt(url.searchParams.get("year") || String(new Date().getFullYear()))
  const employeeId = url.searchParams.get("employeeId") || ""

  const isEmployeeOnly = ctx.user.role === "EMPLOYEE"
  const targetEmployeeId = isEmployeeOnly ? ctx.user.employeeId : employeeId || null

  const balances = await db.leaveBalance.findMany({
    where: {
      tenantId: tid, year,
      ...(targetEmployeeId ? { employeeId: targetEmployeeId } : {}),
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
