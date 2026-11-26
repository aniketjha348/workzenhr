import { db } from "@/lib/db"
import { ApiError, requireTenant, route } from "@/lib/server/api"
import { canManageEmployee } from "@/lib/server/authorization"
import { getDocument } from "@/lib/server/storage"

/**
 * Serve a stored punch selfie. The employee themself or someone who can manage
 * them (HR / their manager) — never the whole workspace.
 */
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const employeeId = url.searchParams.get("employeeId") || ""
  const date = url.searchParams.get("date") || ""
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) throw new ApiError(422, "Invalid date parameter")

  const isSelf = ctx.user.employeeId === employeeId
  if (!isSelf && !(await canManageEmployee(ctx, employeeId))) {
    throw new ApiError(403, "You can only view selfies for yourself or employees you manage", "NO_PERMISSION")
  }

  const record = await db.attendanceRecord.findFirst({
    where: { tenantId: tid, employeeId, date, selfiePath: { not: null } },
    select: { selfiePath: true },
  })
  if (!record?.selfiePath) throw new ApiError(404, "No selfie stored for this punch", "NO_SELFIE")

  const data = await getDocument(record.selfiePath, tid)
  return new Response(data as unknown as BodyInit, {
    headers: { "Content-Type": "image/jpeg", "Cache-Control": "private, max-age=300" },
  })
})
