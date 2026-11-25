import { db } from "@/lib/db"
import { requireTenant, route } from "@/lib/server/api"
import { localNow } from "@/lib/time-ist"
import { employeeScope, ORG_ATTENDANCE_ROLES } from "@/lib/server/authorization"
import { toCsv } from "@/lib/server/csv"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "attendance:read")
  const tid = ctx.tenant.id
  const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
  const employeeFilter = scope ? { employeeId: { in: scope } } : {}
  const url = new URL(req.url)
  const date = url.searchParams.get("date") || localNow(ctx.tenant.timezone).date
  const from = url.searchParams.get("from")
  const to = url.searchParams.get("to")

  const employees = await db.employee.findMany({
    where: { tenantId: tid, deletedAt: null, ...(scope ? { id: { in: scope } } : {}) },
    orderBy: { employeeCode: "asc" },
    select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } },
  })

  let header: string[]
  let rows: Array<Array<string | number | null | undefined>>
  let filename: string
  if (from && to) {
    const records = await db.attendanceRecord.findMany({ where: { tenantId: tid, ...employeeFilter, date: { gte: from, lte: to } } })
    const byEmployee = new Map<string, typeof records>()
    for (const record of records) {
      const list = byEmployee.get(record.employeeId) || []
      list.push(record)
      byEmployee.set(record.employeeId, list)
    }
    header = ["Employee Code", "Name", "Department", "Present", "Late", "Absent", "Leave", "Half Day", "Overtime (min)", "Days Marked"]
    rows = employees.map((employee) => {
      const employeeRecords = byEmployee.get(employee.id) || []
      return [
        employee.employeeCode, `${employee.firstName} ${employee.lastName}`, employee.department?.name || "",
        employeeRecords.filter((record) => record.status === "PRESENT" || record.status === "LATE").length,
        employeeRecords.filter((record) => record.status === "LATE").length,
        employeeRecords.filter((record) => record.status === "ABSENT").length,
        employeeRecords.filter((record) => record.status === "LEAVE").length,
        employeeRecords.filter((record) => record.status === "HALF_DAY").length,
        employeeRecords.reduce((sum, record) => sum + (record.overtimeMinutes || 0), 0),
        employeeRecords.length,
      ]
    })
    filename = `attendance_${from}_to_${to}.csv`
  } else {
    const records = await db.attendanceRecord.findMany({ where: { tenantId: tid, ...employeeFilter, date } })
    const byEmployee = new Map(records.map((record) => [record.employeeId, record]))
    header = ["Employee Code", "Name", "Department", "Date", "Status", "Check In", "Check Out", "Worked (min)", "Late (min)", "Overtime (min)", "Note"]
    rows = employees.map((employee) => {
      const record = byEmployee.get(employee.id)
      return [
        employee.employeeCode, `${employee.firstName} ${employee.lastName}`, employee.department?.name || "", date,
        record?.status || "NOT_MARKED", record?.checkInAt || "", record?.checkOutAt || "",
        record?.workedMinutes ?? "", record?.lateMinutes ?? "", record?.overtimeMinutes ?? "", record?.note || "",
      ]
    })
    filename = `attendance_${date}.csv`
  }

  return new Response(toCsv(header, rows), {
    headers: { "Content-Type": "text/csv; charset=utf-8", "Content-Disposition": `attachment; filename="${filename}"` },
  })
})
