import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { notifyTenantUsers } from "@/lib/server/api"
import { employeeScope, ORG_ATTENDANCE_ROLES } from "@/lib/server/authorization"
import { deriveLopDays } from "@/lib/payroll-engine/lop"

// attendance correction requests (HR approves)
const schema = z.object({
  status: z.enum(["PRESENT", "ABSENT", "LEAVE", "HALF_DAY", "LATE"]).optional(),
  checkInAt: z.string().optional().nullable(),
  checkOutAt: z.string().optional().nullable(),
  note: z.string().max(200).optional().nullable(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "attendance:write")
  const { id } = await params
  const tid = ctx.tenant.id
  const rec = await db.attendanceRecord.findFirst({ where: { id, tenantId: tid } })
  if (!rec) throw new ApiError(404, "Attendance record not found")
  // Managers may correct only their own/team records (same scope as GET/POST).
  const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
  if (scope !== null && !scope.includes(rec.employeeId) && rec.employeeId !== ctx.user.employeeId) {
    throw new ApiError(403, "You can only correct attendance for yourself and your team", "NO_PERMISSION")
  }
  const body = await parseBody(req, schema)

  // A correction must carry its LOP consequence: changing ABSENT to PRESENT
  // without touching lopDays used to keep paying the employee a day less.
  const nextStatus = body.status ?? rec.status
  const nextNote = body.note !== undefined ? body.note : rec.note
  const lopDays = deriveLopDays({ status: nextStatus, note: nextNote })

  const updated = await db.attendanceRecord.update({
    where: { id },
    data: {
      ...(body.status ? { status: body.status } : {}),
      ...(body.checkInAt !== undefined ? { checkInAt: body.checkInAt } : {}),
      ...(body.checkOutAt !== undefined ? { checkOutAt: body.checkOutAt } : {}),
      ...(body.note !== undefined ? { note: body.note } : {}),
      lopDays,
      correctedBy: ctx.user.email,
    },
  })
  await auditTenant(tid, ctx.user, "attendance.corrected", { entityType: "AttendanceRecord", entityId: id, meta: { date: rec.date, employeeId: rec.employeeId } })
  await notifyTenantUsers(tid, { toEmails: [ctx.user.email], title: "Attendance corrected", body: `Attendance for ${rec.date} was updated by ${ctx.user.name}.`, kind: "SUCCESS" })
  return ok({ ok: true, record: updated })
})
