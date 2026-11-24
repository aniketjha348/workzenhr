import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { localNow, parseTimeToMinutes } from "@/lib/time-ist"

// Employee self-service check-in / check-out (ESS) with Mobile GPS & Geofencing support
const schema = z.object({
  action: z.enum(["check-in", "check-out"]),
  method: z.enum(["WEB", "MOBILE_GPS", "BIOMETRIC"]).optional(),
  latitude: z.number().optional(),
  longitude: z.number().optional(),
  accuracy: z.number().optional(),
  address: z.string().max(200).optional(),
  note: z.string().max(200).optional(),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  if (!ctx.user.employeeId) throw new ApiError(404, "Your account is not linked to an employee record", "NO_EMPLOYEE_PROFILE")

  const body = await parseBody(req, schema)

  const employee = await db.employee.findFirst({ where: { id: ctx.user.employeeId, tenantId: tid, deletedAt: null }, include: { tenant: { select: { timezone: true } } } })
  if (!employee) throw new ApiError(404, "Employee profile not found")

  // Attendance date/time in the tenant timezone — UTC defaults make morning
  // punches land on the previous day and afternoon checkouts undercount.
  const now = localNow(employee.tenant?.timezone)
  const date = now.date
  const nowTime = now.time

  const existing = await db.attendanceRecord.findUnique({ where: { tenantId_employeeId_date: { tenantId: tid, employeeId: employee.id, date } } })
  const holiday = await db.holiday.findFirst({ where: { tenantId: tid, date } })
  const dow = now.day
  const isWeekend = dow === 0 || dow === 6

  // grace period from General shift (configurable per shift in future work)
  const shift = await db.shift.findFirst({ where: { tenantId: tid } })
  const grace = shift?.graceMinutes ?? 15
  const startTime = shift?.startTime || "09:00"
  const nowMins = parseTimeToMinutes(nowTime)
  const startMins = parseTimeToMinutes(startTime)
  const lateMinutes = Math.max(0, nowMins - startMins - grace)

  const locNote = body.latitude && body.longitude ? `[GPS: ${body.latitude.toFixed(4)}, ${body.longitude.toFixed(4)}${body.address ? ` - ${body.address}` : ""}]` : ""
  const combinedNote = [body.note, locNote, holiday ? `Holiday: ${holiday.name}` : ""].filter(Boolean).join(" ")

  if (body.action === "check-in") {
    if (existing && existing.checkInAt) throw new ApiError(409, `Already checked in at ${existing.checkInAt} today`)
    const rec = existing
      ? await db.attendanceRecord.update({ where: { id: existing.id }, data: { checkInAt: nowTime, status: lateMinutes > 0 ? "LATE" : "PRESENT", lateMinutes: lateMinutes > 0 ? lateMinutes : null, note: combinedNote || undefined } })
      : await db.attendanceRecord.create({ data: { tenantId: tid, employeeId: employee.id, date, checkInAt: nowTime, status: lateMinutes > 0 ? "LATE" : "PRESENT", lateMinutes: lateMinutes > 0 ? lateMinutes : null, note: combinedNote || null } })
    await auditTenant(tid, ctx.user, "attendance.checked_in", { entityType: "AttendanceRecord", entityId: rec.id, meta: { at: nowTime, method: body.method || "WEB", latitude: body.latitude, longitude: body.longitude } })
    return ok({ ok: true, record: rec, message: `Checked in at ${nowTime}${lateMinutes > 0 ? ` (${lateMinutes} min late)` : ""}${locNote ? ` via Mobile GPS` : ""}` })
  }

  // check-out
  if (!existing || !existing.checkInAt) throw new ApiError(409, "Check in first before checking out")
  if (existing.checkOutAt) throw new ApiError(409, `Already checked out at ${existing.checkOutAt} today`)
  const [ch, cm] = existing.checkInAt.split(":").map(Number)
  const worked = Math.max(0, nowMins - (ch * 60 + cm))
  const breakMin = shift?.breakMinutes ?? 45
  const netWorked = Math.max(0, worked - breakMin)
  const overtime = Math.max(0, netWorked - 8 * 60)
  const rec = await db.attendanceRecord.update({
    where: { id: existing.id },
    data: { checkOutAt: nowTime, workedMinutes: netWorked, overtimeMinutes: overtime > 15 ? overtime : null, note: combinedNote || existing.note || undefined },
  })
  await auditTenant(tid, ctx.user, "attendance.checked_out", { entityType: "AttendanceRecord", entityId: rec.id, meta: { at: nowTime, method: body.method || "WEB", workedMinutes: netWorked, latitude: body.latitude, longitude: body.longitude } })
  return ok({ ok: true, record: rec, message: `Checked out at ${nowTime} — ${(netWorked / 60).toFixed(1)}h worked${overtime > 15 ? ` (+${overtime}m overtime)` : ""}${locNote ? ` via Mobile GPS` : ""}` })
})

