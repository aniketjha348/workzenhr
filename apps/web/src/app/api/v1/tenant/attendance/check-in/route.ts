import { readJson } from "@/lib/server/json"
import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { localNow, parseTimeToMinutes } from "@/lib/time-ist"
import { putDocument } from "@/lib/server/storage"

// Employee self-service check-in / check-out (ESS) with Mobile GPS & Geofencing support
const SELFIE_MAX_BYTES = 400 * 1024
const schema = z.object({
  action: z.enum(["check-in", "check-out"]),
  method: z.enum(["WEB", "MOBILE_GPS", "BIOMETRIC"]).optional(),
  latitude: z.number().min(-90).max(90).optional(),
  longitude: z.number().min(-180).max(180).optional(),
  accuracy: z.number().min(0).max(100000).optional(),
  address: z.string().max(200).optional(),
  note: z.string().max(200).optional(),
  /** Optional punch selfie as a JPEG data URL — stored and linked to the record. */
  selfieImage: z.string().max(SELFIE_MAX_BYTES + 200).optional(),
})

/** Decode and validate a selfie data URL; returns null when absent. */
function decodeSelfie(dataUrl: string | undefined): { buffer: Buffer } | { error: string } {
  if (!dataUrl) return { buffer: Buffer.alloc(0) } // caller treats empty as absent
  const match = /^data:image\/(jpeg|png);base64,([A-Za-z0-9+/=]+)$/.exec(dataUrl)
  if (!match) return { error: "Selfie must be a JPEG or PNG image" }
  const buffer = Buffer.from(match[2], "base64")
  if (buffer.length === 0) return { error: "Selfie image is empty" }
  if (buffer.length > SELFIE_MAX_BYTES) return { error: "Selfie is too large (max 400 KB)" }
  return { buffer }
}

/** Great-circle distance in metres (haversine). */
function distanceMeters(aLat: number, aLng: number, bLat: number, bLng: number): number {
  const rad = (deg: number) => (deg * Math.PI) / 180
  const dLat = rad(bLat - aLat)
  const dLng = rad(bLng - aLng)
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(rad(aLat)) * Math.cos(rad(bLat)) * Math.sin(dLng / 2) ** 2
  return 2 * 6_371_000 * Math.asin(Math.min(1, Math.sqrt(h)))
}

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  if (!ctx.user.employeeId) throw new ApiError(404, "Your account is not linked to an employee record", "NO_EMPLOYEE_PROFILE")

  const body = await parseBody(req, schema)

  const employee = await db.employee.findFirst({ where: { id: ctx.user.employeeId, tenantId: tid, deletedAt: null }, include: { tenant: { select: { timezone: true } }, shift: true } })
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

  // Tenant settings: geofence enforcement + holiday punching policy.
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = readJson<Record<string, unknown>>(settingsRow?.data, {})
  // Multi-branch: geofence may be a list of office locations; a punch passes
  // when it falls inside ANY branch. The legacy single-location shape is honoured.
  const rawGeofence = settings.geofence as { latitude?: number; longitude?: number; radiusMeters?: number } | { latitude?: number; longitude?: number; radiusMeters?: number }[] | undefined
  const geofences = (Array.isArray(rawGeofence) ? rawGeofence : rawGeofence ? [rawGeofence] : [])
    .filter((g) => Number.isFinite(g.latitude) && Number.isFinite(g.longitude) && (g.radiusMeters || 0) > 0)
  if (geofences.length > 0) {
    if (typeof body.latitude !== "number" || typeof body.longitude !== "number") {
      throw new ApiError(422, "Location is required to punch attendance for this office. Enable location access and try again.", "LOCATION_REQUIRED")
    }
    const distances = geofences.map((g) => ({ name: (g as { name?: string }).name, distance: distanceMeters(g.latitude as number, g.longitude as number, body.latitude as number, body.longitude as number), radius: g.radiusMeters as number }))
    const inside = distances.find((d) => d.distance <= d.radius)
    if (!inside) {
      const nearest = distances.reduce((a, b) => (a.distance <= b.distance ? a : b))
      throw new ApiError(
        403,
        `You are about ${Math.round(nearest.distance)} m from the nearest office${nearest.name ? ` (${nearest.name})` : ""}; attendance is allowed within ${nearest.radius} m of any office location.`,
        "OUTSIDE_GEOFENCE",
      )
    }
  }
  if (holiday && settings.allowHolidayPunch === false) {
    throw new ApiError(409, `Today is a holiday (${holiday.name}) — attendance cannot be punched.`, "HOLIDAY_PUNCH_BLOCKED")
  }

  // Selfie verification: optional unless the tenant requires it. Stored via the
  // same document storage as employee documents (S3 in production).
  const selfie = decodeSelfie(body.selfieImage)
  if ("error" in selfie) throw new ApiError(422, selfie.error, "INVALID_SELFIE")
  const selfieRequired = settings.requireSelfiePunch === true
  let selfiePath: string | undefined
  if (selfie.buffer.length > 0) {
    selfiePath = `attendance-selfies/${tid}/${employee.id}/${date}-${body.action === "check-in" ? "in" : "out"}.jpg`
    await putDocument(selfiePath, selfie.buffer, "image/jpeg")
  } else if (selfieRequired) {
    throw new ApiError(422, "A selfie is required to punch attendance for this workspace. Allow camera access and try again.", "SELFIE_REQUIRED")
  }

  // The employee's assigned shift drives grace/late/break/OT math; employees
  // without an assignment fall back to the tenant's first shift.
  const shift = employee.shift || (await db.shift.findFirst({ where: { tenantId: tid }, orderBy: { createdAt: "asc" } }))
  const grace = shift?.graceMinutes ?? 15
  const startTime = shift?.startTime || "09:00"
  const nowMins = parseTimeToMinutes(nowTime)
  const startMins = parseTimeToMinutes(startTime)
  const lateMinutes = Math.max(0, nowMins - startMins - grace)

  // Keep the day's nature visible without treating an approved holiday/weekend
  // punch as absence — payroll only docks explicit LOP.
  const punchStatus = holiday ? "HOLIDAY" : isWeekend ? "WEEKEND" : lateMinutes > 0 ? "LATE" : "PRESENT"
  const locNote = body.latitude && body.longitude ? `[GPS: ${body.latitude.toFixed(4)}, ${body.longitude.toFixed(4)}${body.address ? ` - ${body.address}` : ""}]` : ""
  const combinedNote = [body.note, locNote, holiday ? `Holiday: ${holiday.name}` : ""].filter(Boolean).join(" ")

  if (body.action === "check-in") {
    if (existing && existing.checkInAt) throw new ApiError(409, `Already checked in at ${existing.checkInAt} today`)
    const rec = existing
      ? await db.attendanceRecord.update({ where: { id: existing.id }, data: { checkInAt: nowTime, status: punchStatus, lateMinutes: lateMinutes > 0 ? lateMinutes : null, lopDays: 0, note: combinedNote || undefined, ...(selfiePath ? { selfiePath } : {}) } })
      : await db.attendanceRecord.create({ data: { tenantId: tid, employeeId: employee.id, date, checkInAt: nowTime, status: punchStatus, lateMinutes: lateMinutes > 0 ? lateMinutes : null, lopDays: 0, note: combinedNote || null, selfiePath: selfiePath || null } })
    await auditTenant(tid, ctx.user, "attendance.checked_in", { entityType: "AttendanceRecord", entityId: rec.id, meta: { at: nowTime, method: body.method || "WEB", latitude: body.latitude, longitude: body.longitude, selfie: Boolean(selfiePath) } })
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
    data: { checkOutAt: nowTime, workedMinutes: netWorked, overtimeMinutes: overtime > 15 ? overtime : null, note: combinedNote || existing.note || undefined, ...(selfiePath ? { selfiePath } : {}) },
  })
  await auditTenant(tid, ctx.user, "attendance.checked_out", { entityType: "AttendanceRecord", entityId: rec.id, meta: { at: nowTime, method: body.method || "WEB", workedMinutes: netWorked, latitude: body.latitude, longitude: body.longitude, selfie: Boolean(selfiePath) } })
  return ok({ ok: true, record: rec, message: `Checked out at ${nowTime} — ${(netWorked / 60).toFixed(1)}h worked${overtime > 15 ? ` (+${overtime}m overtime)` : ""}${locNote ? ` via Mobile GPS` : ""}` })
})

