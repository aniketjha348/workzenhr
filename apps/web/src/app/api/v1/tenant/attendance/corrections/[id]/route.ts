import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers } from "@/lib/server/api"
import { canManageEmployee } from "@/lib/server/authorization"
import { deriveLopDays } from "@/lib/payroll-engine/lop"

const ATTENDANCE_STATUSES = ["PRESENT", "ABSENT", "LEAVE", "HALF_DAY", "LATE"] as const
type AttendanceStatusValue = (typeof ATTENDANCE_STATUSES)[number]

/**
 * Stored correction requests carry the requested status as free text. Narrow it
 * before it reaches the enum column (Postgres) — an unrecognised value falls back
 * to PRESENT instead of failing the whole approval.
 */
function asAttendanceStatus(value: string): AttendanceStatusValue {
  return (ATTENDANCE_STATUSES as readonly string[]).includes(value) ? (value as AttendanceStatusValue) : "PRESENT"
}

import { localNow, parseTimeToMinutes } from "@/lib/time-ist"

const schema = z.object({
  action: z.enum(["approve", "reject"]),
  note: z.string().max(200).optional(),
})

/**
 * Approve or reject an attendance correction request. Approvers are HR/owner
 * roles and the employee's own manager — the same people who can manage the
 * employee elsewhere. Approval applies the requested values to the attendance
 * record with the approver's name (correctedBy), so payroll sees the fix.
 */
export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "attendance:write")
  const { id } = await params
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)

  const correction = await db.attendanceCorrection.findFirst({
    where: { id, tenantId: tid },
    include: { employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, tenant: { select: { timezone: true } } } } },
  })
  if (!correction) throw new ApiError(404, "Correction request not found")
  if (correction.status !== "PENDING") throw new ApiError(409, `This correction was already ${correction.status.toLowerCase()}`)
  if (!(await canManageEmployee(ctx, correction.employeeId))) {
    throw new ApiError(403, "You can only decide corrections for employees you manage", "NO_PERMISSION")
  }

  if (body.action === "reject") {
    const updated = await db.attendanceCorrection.update({
      where: { id },
      data: { status: "REJECTED", decidedBy: ctx.user.email, decisionNote: body.note || null, decidedAt: new Date() },
    })
    await auditTenant(tid, ctx.user, "attendance.correction_rejected", { entityType: "AttendanceCorrection", entityId: id, meta: { date: correction.date } })
    await notifyTenantUsers(tid, {
      toEmails: [correction.requestedBy],
      title: "Attendance correction rejected",
      body: `Your correction for ${correction.date} was rejected.${body.note ? ` Note: ${body.note}` : ""}`,
      kind: "WARNING",
    })
    return ok({ ok: true, correction: updated, message: "Correction rejected." })
  }

  // Approve → apply to the attendance record (idempotent upsert per day).
  const emp = correction.employee
  const now = localNow(emp.tenant?.timezone)
  const isToday = correction.date === now.date
  const existing = await db.attendanceRecord.findUnique({
    where: { tenantId_employeeId_date: { tenantId: tid, employeeId: correction.employeeId, date: correction.date } },
  })

  const lopDays = deriveLopDays({ status: asAttendanceStatus(correction.requestedStatus), note: correction.reason })
  let workedMinutes: number | null = existing?.workedMinutes ?? null
  if (correction.requestedCheckIn && correction.requestedCheckOut) {
    workedMinutes = Math.max(0, parseTimeToMinutes(correction.requestedCheckOut) - parseTimeToMinutes(correction.requestedCheckIn))
  }

  const record = existing
    ? await db.attendanceRecord.update({
        where: { id: existing.id },
        data: {
          status: asAttendanceStatus(correction.requestedStatus),
          ...(correction.requestedCheckIn ? { checkInAt: correction.requestedCheckIn } : {}),
          ...(correction.requestedCheckOut ? { checkOutAt: correction.requestedCheckOut } : {}),
          workedMinutes,
          lopDays,
          correctedBy: ctx.user.email,
          note: [existing.note, `Corrected via approved request (${correction.id})`].filter(Boolean).join(" | "),
        },
      })
    : await db.attendanceRecord.create({
        data: {
          tenantId: tid,
          employeeId: correction.employeeId,
          date: correction.date,
          status: asAttendanceStatus(correction.requestedStatus),
          checkInAt: correction.requestedCheckIn || null,
          checkOutAt: correction.requestedCheckOut || null,
          workedMinutes,
          lopDays,
          correctedBy: ctx.user.email,
          note: `Corrected via approved request (${correction.id})`,
        },
      })

  const updated = await db.attendanceCorrection.update({
    where: { id },
    data: { status: "APPROVED", decidedBy: ctx.user.email, decisionNote: body.note || null, decidedAt: new Date() },
  })
  await auditTenant(tid, ctx.user, "attendance.correction_approved", {
    entityType: "AttendanceCorrection",
    entityId: id,
    meta: { date: correction.date, appliedStatus: correction.requestedStatus, recordId: record.id, isToday },
  })
  await notifyTenantUsers(tid, {
    toEmails: [correction.requestedBy],
    title: "Attendance correction approved",
    body: `Your correction for ${correction.date} was approved and applied to your attendance.`,
    kind: "SUCCESS",
  })
  return ok({ ok: true, correction: updated, record, message: "Correction approved and applied." })
})
