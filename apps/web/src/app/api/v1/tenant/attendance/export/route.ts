import { db } from "@/lib/db"
import { requireTenant, route } from "@/lib/server/api"

function csvEscape(v: string | number | null | undefined): string {
  const s = v == null ? "" : String(v)
  return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
}

/** Attendance CSV export — single day (?date=) or range (?from=&to=). */
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const date = url.searchParams.get("date") || new Date().toISOString().slice(0, 10)
  const from = url.searchParams.get("from")
  const to = url.searchParams.get("to")

  const employees = await db.employee.findMany({
    where: { tenantId: tid, deletedAt: null },
    orderBy: { employeeCode: "asc" },
    select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } },
  })

  let header: string[]
  let lines: string[][]
  let filename: string

  if (from && to) {
    const records = await db.attendanceRecord.findMany({ where: { tenantId: tid, date: { gte: from, lte: to } } })
    const byEmp = new Map<string, typeof records>()
    for (const r of records) {
      const list = byEmp.get(r.employeeId) || []
      list.push(r)
      byEmp.set(r.employeeId, list)
    }
    header = ["Employee Code", "Name", "Department", "Present", "Late", "Absent", "Leave", "Half Day", "Overtime (min)", "Days Marked"]
    lines = employees.map((e) => {
      const recs = byEmp.get(e.id) || []
      return [
        e.employeeCode, `${e.firstName} ${e.lastName}`, e.department?.name || "",
        recs.filter((r) => r.status === "PRESENT" || r.status === "LATE").length,
        recs.filter((r) => r.status === "LATE").length,
        recs.filter((r) => r.status === "ABSENT").length,
        recs.filter((r) => r.status === "LEAVE").length,
        recs.filter((r) => r.status === "HALF_DAY").length,
        recs.reduce((s, r) => s + (r.overtimeMinutes || 0), 0),
        recs.length,
      ].map(csvEscape)
    })
    filename = `attendance_${from}_to_${to}.csv`
  } else {
    const records = await db.attendanceRecord.findMany({ where: { tenantId: tid, date } })
    const recMap = new Map(records.map((r) => [r.employeeId, r]))
    header = ["Employee Code", "Name", "Department", "Date", "Status", "Check In", "Check Out", "Worked (min)", "Late (min)", "Overtime (min)", "Note"]
    lines = employees.map((e) => {
      const r = recMap.get(e.id)
      return [
        e.employeeCode, `${e.firstName} ${e.lastName}`, e.department?.name || "", date,
        r?.status || "NOT_MARKED", r?.checkInAt || "", r?.checkOutAt || "",
        r?.workedMinutes ?? "", r?.lateMinutes ?? "", r?.overtimeMinutes ?? "", r?.note || "",
      ].map(csvEscape)
    })
    filename = `attendance_${date}.csv`
  }

  const csv = [header.map(csvEscape).join(","), ...lines.map((l) => l.join(","))].join("\n")
  return new Response(csv, {
    headers: {
      "Content-Type": "text/csv; charset=utf-8",
      "Content-Disposition": `attachment; filename="${filename}"`,
    },
  })
})
