import { db } from "@/lib/db"
import { ok, requireTenant, route } from "@/lib/server/api"

const MAX_OPTIONS = 50

/**
 * Lightweight employee lookup for pickers (manager, interviewer, payroll
 * structure, on-behalf leave, ...). Deliberately narrow: identity fields only,
 * never statutory or bank data, and a hard result cap so a 10,000-person
 * workspace can still back a type-ahead dropdown without loading the roster.
 */
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "employees:read")
  const url = new URL(req.url)
  const q = (url.searchParams.get("q") || "").trim()
  const id = (url.searchParams.get("id") || "").trim()
  const requested = Number.parseInt(url.searchParams.get("limit") || "20", 10)
  const limit = Math.min(MAX_OPTIONS, Math.max(1, Number.isFinite(requested) ? requested : 20))

  const where = {
    tenantId: ctx.tenant.id,
    deletedAt: null,
    ...(id ? { id } : {}),
    ...(q ? {
      OR: [
        { firstName: { contains: q } },
        { lastName: { contains: q } },
        { email: { contains: q } },
        { employeeCode: { contains: q } },
      ],
    } : {}),
  }

  const employees = await db.employee.findMany({
    where,
    // Active people first so the most likely pick is never buried by leavers.
    orderBy: [{ employmentStatus: "asc" }, { firstName: "asc" }, { lastName: "asc" }],
    take: id ? 1 : limit,
    select: {
      id: true, firstName: true, lastName: true, employeeCode: true,
      email: true, employmentStatus: true,
    },
  })

  return ok({ employees })
})
