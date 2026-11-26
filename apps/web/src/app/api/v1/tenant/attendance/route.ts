import { z } from "zod"
import { db } from "@/lib/db"
import { isoDateSchema } from "@/lib/payroll-engine/validation"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import {employeeScope, ORG_ATTENDANCE_ROLES, employeeScopeWhere} from "@/lib/server/authorization"
import { deriveLopDays } from "@/lib/payroll-engine/lop"
import { localNow } from "@/lib/time-ist"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
  const employeeFilter = employeeScopeWhere(scope)
  const url = new URL(req.url)
  const date = url.searchParams.get("date") || localNow(ctx.tenant.timezone).date
  const from = url.searchParams.get("from")
  const to = url.searchParams.get("to")
  const departmentId = url.searchParams.get("departmentId") || ""
  const q = url.searchParams.get("q") || ""

  const employeeWhere = { tenantId: tid, deletedAt: null, ...employeeScopeWhere(scope, "id"), ...(departmentId ? { departmentId } : {}), ...(q ? { OR: [{ firstName: { contains: q } }, { lastName: { contains: q } }, { employeeCode: { contains: q } }] } : {}) }

  if (from && to) {
    // range report
    const [records, employees] = await Promise.all([
      db.attendanceRecord.findMany({ where: { tenantId: tid, ...employeeFilter, date: { gte: from, lte: to } }, orderBy: { date: "desc" } }),
      db.employee.findMany({ where: employeeWhere, select: { id: true, firstName: true, lastName: true, employeeCode: true, departmentId: true, employmentStatus: true } }),
    ])
    const recByEmp = new Map<string, typeof records>()
    for (const r of records) {
      const list = recByEmp.get(r.employeeId) || []
      list.push(r); recByEmp.set(r.employeeId, list)
    }
    const summary = employees.map((e) => {
      const recs = recByEmp.get(e.id) || []
      return {
        employee: e,
        present: recs.filter((r) => r.status === "PRESENT" || r.status === "LATE").length,
        late: recs.filter((r) => r.status === "LATE").length,
        absent: recs.filter((r) => r.status === "ABSENT").length,
        leave: recs.filter((r) => r.status === "LEAVE").length,
        halfDay: recs.filter((r) => r.status === "HALF_DAY").length,
        overtime: recs.reduce((s, r) => s + (r.overtimeMinutes || 0), 0),
        marked: recs.length,
      }
    })
    return ok({ mode: "range", from, to, summaryRange: summary })
  }

  // single-day attendance sheet
  const [employees, records] = await Promise.all([
    db.employee.findMany({ where: employeeWhere, orderBy: { employeeCode: "asc" }, include: { department: { select: { name: true } } } }),
    db.attendanceRecord.findMany({ where: { tenantId: tid, ...employeeFilter, date } })
  ])
  const recMap = new Map(records.map((r) => [r.employeeId, r]))
  const holiday = await db.holiday.findFirst({ where: { tenantId: tid, date } })
  return ok({
    mode: "day", date,
    isHoliday: !!holiday, holidayName: holiday?.name ?? null,
    rows: employees.map((e) => {
      const r = recMap.get(e.id)
      return {
        employeeId: e.id, name: `${e.firstName} ${e.lastName}`, code: e.employeeCode,
        department: e.department?.name || "—",
        status: r?.status || "NOT_MARKED", checkInAt: r?.checkInAt || null, checkOutAt: r?.checkOutAt || null,
        workedMinutes: r?.workedMinutes || null, lateMinutes: r?.lateMinutes || null, overtimeMinutes: r?.overtimeMinutes || null,
        lopDays: r?.lopDays || 0,
        note: r?.note || null, recordId: r?.id || null,
      }
    }),
    summary: {
      present: records.filter((r) => r.status === "PRESENT" || r.status === "LATE").length,
      late: records.filter((r) => r.status === "LATE").length,
      halfDay: records.filter((r) => r.status === "HALF_DAY").length,
      absent: records.filter((r) => r.status === "ABSENT").length,
      leave: records.filter((r) => r.status === "LEAVE").length,
      notMarked: employees.length - records.length,
    },
  })
})

// bulk mark attendance for a day
const timeSchema = z.string().regex(/^([01]\d|2[0-3]):[0-5]\d$/, "Time must be HH:MM")
const bulkSchema = z.object({
  date: isoDateSchema,
  marks: z.array(z.object({
    employeeId: z.string(),
    status: z.enum(["PRESENT", "ABSENT", "LEAVE", "HALF_DAY", "LATE", "HOLIDAY", "WEEKEND"]),
    checkInAt: timeSchema.optional().nullable(),
    checkOutAt: timeSchema.optional().nullable(),
    note: z.string().max(200).optional().nullable(),
  })).min(1).max(500),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:write")
  const tid = ctx.tenant.id
  const body = await parseBody(req, bulkSchema)
  const validEmployees = await db.employee.findMany({ where: { tenantId: tid, deletedAt: null }, select: { id: true } })
  const valid = new Set(validEmployees.map((e) => e.id))
  // Managers may only mark their own attendance and their team's — attendance
  // feeds LOP/payroll, so out-of-scope marks are rejected, not silently dropped.
  const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
  const allowed = scope === null ? null : new Set([...scope, ...(ctx.user.employeeId ? [ctx.user.employeeId] : [])])
  for (const mark of body.marks) {
    if (!valid.has(mark.employeeId)) throw new ApiError(422, "Unknown employee in attendance marks")
    if (allowed && !allowed.has(mark.employeeId)) {
      throw new ApiError(403, "You can only mark attendance for yourself and your team", "NO_PERMISSION")
    }
  }
  const validMarks = body.marks.filter((m) => valid.has(m.employeeId))
  await db.$transaction(async (tx) => {
    for (const m of validMarks) {
      const worked = m.checkInAt && m.checkOutAt ? minutesBetween(m.checkInAt, m.checkOutAt) : null
      // LOP is explicit: unpaid days carry it, paid leave does not.
      // Same rule payroll uses — an approved (paid) half-day must not lose pay.
      const lopDays = deriveLopDays({ status: m.status, note: m.note })
      await tx.attendanceRecord.upsert({
        where: { tenantId_employeeId_date: { tenantId: tid, employeeId: m.employeeId, date: body.date } },
        create: {
          tenantId: tid, employeeId: m.employeeId, date: body.date,
          status: m.status, checkInAt: m.checkInAt || null, checkOutAt: m.checkOutAt || null,
          workedMinutes: worked, note: m.note || null, lopDays,
        },
        update: { status: m.status, checkInAt: m.checkInAt || null, checkOutAt: m.checkOutAt || null, workedMinutes: worked, note: m.note || null, lopDays, correctedBy: ctx.user.email },
      })
    }
  })
  const upserts = validMarks.length
  await auditTenant(tid, ctx.user, "attendance.marked", { entityType: "AttendanceRecord", meta: { date: body.date, count: upserts } })
  return ok({ ok: true, updated: upserts })
})

function minutesBetween(a: string, b: string): number {
  const [ah, am] = a.split(":").map(Number)
  const [bh, bm] = b.split(":").map(Number)
  let mins = (bh * 60 + bm) - (ah * 60 + am)
  if (mins < 0) mins += 24 * 60
  return mins
}
