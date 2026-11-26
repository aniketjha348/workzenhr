// Reports computation + CSV serialization, shared by the JSON report API and
// the CSV export endpoint so the two can never drift apart.
import { db } from "@/lib/db"
import { localNow, addDaysISO } from "@/lib/time-ist"
import { ApiError, assertPayrollReporter } from "@/lib/server/api"
import {employeeScope, ORG_ATTENDANCE_ROLES, employeeScopeWhere} from "@/lib/server/authorization"
import { ORG_REPORT_ROLES } from "@/lib/roles"
import type { TenantCtx } from "@/lib/server/auth"

/** Organization-wide workforce analytics: HR/payroll only, never team leads. */
export function assertOrgReporter(ctx: { user: { role: string } }) {
  if (!ORG_REPORT_ROLES.has(ctx.user.role)) {
    throw new ApiError(403, "Organization-wide reports are restricted to HR and payroll roles", "NO_PERMISSION")
  }
}

export const REPORT_TYPES = ["headcount", "attendance", "leave", "payroll", "attrition", "recruitment"] as const
export type ReportType = (typeof REPORT_TYPES)[number]

export function isReportType(type: string): type is ReportType {
  return (REPORT_TYPES as readonly string[]).includes(type)
}

/** Compute one report from live tenant data, never hardcoded. */
export async function computeReport(ctx: TenantCtx, tid: string, type: string): Promise<Record<string, unknown>> {
  if (type === "headcount") {
    assertOrgReporter(ctx)
    const [byDept, byStatus, byType, byMonth] = await Promise.all([
      db.employee.groupBy({ by: ["departmentId"], where: { tenantId: tid, deletedAt: null }, _count: { _all: true } }),
      db.employee.groupBy({ by: ["employmentStatus"], where: { tenantId: tid, deletedAt: null }, _count: { _all: true } }),
      db.employee.groupBy({ by: ["employmentType"], where: { tenantId: tid, deletedAt: null }, _count: { _all: true } }),
      db.employee.findMany({ where: { tenantId: tid }, select: { joiningDate: true, deletedAt: true } }),
    ])
    const depts = await db.department.findMany({ where: { tenantId: tid } })
    const now = new Date()
    const hires: { month: string; count: number }[] = []
    for (let i = 11; i >= 0; i--) {
      const dt = new Date(now.getFullYear(), now.getMonth() - i, 1)
      const key = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}`
      hires.push({ month: dt.toLocaleString("en", { month: "short" }), count: byMonth.filter((e) => e.joiningDate.startsWith(key)).length })
    }
    const totalCount = byDept.reduce((s, r) => s + r._count._all, 0)
    const assigned = depts.reduce((s, d) => s + (byDept.find((r) => r.departmentId === d.id)?._count._all || 0), 0)
    return {
      type,
      total: totalCount,
      byDepartment: [
        ...depts.map((d) => ({ name: d.name, count: byDept.find((r) => r.departmentId === d.id)?._count._all || 0 })),
        // Employees without a department must still appear so buckets sum to total.
        ...(totalCount > assigned ? [{ name: "Unassigned", count: totalCount - assigned }] : []),
      ],
      byStatus: byStatus.map((r) => ({ status: r.employmentStatus, count: r._count._all })),
      byType: byType.map((r) => ({ type: r.employmentType, count: r._count._all })),
      hires,
    }
  }

  if (type === "attendance") {
    const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
    // Business dates come from the workspace, never the server clock: IST reports
    // were a day off between 00:00 and 05:29 local time.
    const today = localNow(ctx.tenant.timezone).date
    const from = addDaysISO(today, -30)
    const records = await db.attendanceRecord.findMany({
      where: { tenantId: tid, date: { gte: from }, ...employeeScopeWhere(scope) },
    })
    const byStatus: Record<string, number> = {}
    for (const r of records) byStatus[r.status] = (byStatus[r.status] || 0) + 1
    const daily: { date: string; present: number; absent: number }[] = []
    for (let i = 13; i >= 0; i--) {
      const day = addDaysISO(today, -i)
      const recs = records.filter((r) => r.date === day)
      daily.push({ date: day.slice(5), present: recs.filter((r) => r.status === "PRESENT" || r.status === "LATE").length, absent: recs.filter((r) => r.status === "ABSENT").length })
    }
    return { type, from, totalRecords: records.length, byStatus, daily, attendanceRate: records.length ? Math.round((records.filter((r) => r.status !== "ABSENT").length / records.length) * 100) : 0 }
  }

  if (type === "leave") {
    const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
    const scoped = employeeScopeWhere(scope)
    const [byStatus, byType, requests] = await Promise.all([
      db.leaveRequest.groupBy({ by: ["status"], where: { tenantId: tid, ...scoped }, _count: { _all: true } }),
      db.leaveRequest.groupBy({ by: ["leaveTypeId"], where: { tenantId: tid, ...scoped }, _count: { _all: true } }),
      db.leaveRequest.findMany({ where: { tenantId: tid, ...scoped }, include: { leaveType: { select: { name: true, code: true } }, employee: { select: { firstName: true, lastName: true } } }, orderBy: { createdAt: "desc" }, take: 50 }),
    ])
    const types = await db.leaveType.findMany({ where: { tenantId: tid } })
    return {
      type,
      byStatus: byStatus.map((r) => ({ status: r.status, count: r._count._all })),
      byType: types.map((t) => ({ name: t.name, code: t.code, count: byType.find((r) => r.leaveTypeId === t.id)?._count._all || 0 })),
      recent: requests,
    }
  }

  if (type === "payroll") {
    assertPayrollReporter(ctx)
    const runs = await db.payrollRun.findMany({ where: { tenantId: tid, status: { in: ["APPROVED", "PAID"] } }, orderBy: { period: "asc" }, take: 12 })
    return {
      type,
      runs: runs.map((r) => ({ period: r.period, status: r.status, employees: r.employeeCount, gross: r.totalGross, deductions: r.totalDeductions, net: r.totalNet })),
      totalPaid: runs.reduce((s, r) => s + r.totalNet, 0),
    }
  }

  if (type === "attrition") {
    assertOrgReporter(ctx)
    const exited = await db.employee.findMany({ where: { tenantId: tid, deletedAt: { not: null } }, select: { deletedAt: true, joiningDate: true, departmentId: true } })
    const active = await db.employee.count({ where: { tenantId: tid, deletedAt: null } })
    const now = new Date()
    const exits: { month: string; count: number }[] = []
    for (let i = 11; i >= 0; i--) {
      const dt = new Date(now.getFullYear(), now.getMonth() - i, 1)
      const key = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}`
      exits.push({ month: dt.toLocaleString("en", { month: "short" }), count: exited.filter((e) => e.deletedAt && e.deletedAt.toISOString().startsWith(key)).length })
    }
    const avgTenureDays = exited.length > 0 ? Math.round(exited.reduce((s, e) => s + (new Date(e.deletedAt!).getTime() - new Date(e.joiningDate).getTime()) / 86400000, 0) / exited.length) : 0
    return { type, activeEmployees: active, totalExits: exited.length, attritionRate: active + exited.length > 0 ? Math.round((exited.length / (active + exited.length)) * 1000) / 10 : 0, exits, avgTenureMonths: Math.round(avgTenureDays / 30) }
  }

  if (type === "recruitment") {
    const [byStage, jobs] = await Promise.all([
      db.application.groupBy({ by: ["stage"], where: { tenantId: tid }, _count: { _all: true } }),
      db.jobOpening.findMany({ where: { tenantId: tid }, include: { _count: { select: { applications: true } } } }),
    ])
    return { type, byStage: byStage.map((r) => ({ stage: r.stage, count: r._count._all })), jobs: jobs.map((j) => ({ title: j.title, status: j.status, applications: j._count.applications })) }
  }

  throw new ApiError(422, `Unknown report type: ${type}`)
}

/**
 * Serialize a computed report as a flat CSV table. Sections keep every facet of
 * a report in one file: `section,bucket,count` for distribution reports and
 * real columns for payroll runs.
 */
export function buildReportCsv(type: string, data: Record<string, unknown>): { filename: string; header: string[]; rows: Array<Array<string | number | null | undefined>> } {
  const filename = `report_${type}_${localNow().date}.csv`
  const dist = (section: string, bucket: unknown, count: unknown): (string | number)[] => [section, String(bucket ?? ""), Number(count ?? 0)]

  if (type === "headcount") {
    return {
      filename,
      header: ["Section", "Bucket", "Count"],
      rows: [
        ...(data.byDepartment as Array<{ name: string; count: number }>).map((r) => dist("department", r.name, r.count)),
        ...(data.byStatus as Array<{ status: string; count: number }>).map((r) => dist("employment_status", r.status, r.count)),
        ...(data.byType as Array<{ type: string; count: number }>).map((r) => dist("employment_type", r.type, r.count)),
        ...(data.hires as Array<{ month: string; count: number }>).map((r) => dist("hires", r.month, r.count)),
        ["total", "employees", Number(data.total)],
      ],
    }
  }

  if (type === "attendance") {
    return {
      filename,
      header: ["Section", "Bucket", "Count"],
      rows: [
        ...Object.entries((data.byStatus as Record<string, number>) || {}).map(([status, count]) => dist("status", status, count)),
        ...(data.daily as Array<{ date: string; present: number; absent: number }>).map((r) => dist("daily_present", r.date, r.present))
          .concat((data.daily as Array<{ date: string; present: number; absent: number }>).map((r) => dist("daily_absent", r.date, r.absent))),
        ["summary", "attendance_rate_percent", Number(data.attendanceRate)],
      ],
    }
  }

  if (type === "leave") {
    return {
      filename,
      header: ["Section", "Bucket", "Count"],
      rows: [
        ...(data.byStatus as Array<{ status: string; count: number }>).map((r) => dist("status", r.status, r.count)),
        ...(data.byType as Array<{ name: string; count: number }>).map((r) => dist("leave_type", r.name, r.count)),
      ],
    }
  }

  if (type === "payroll") {
    return {
      filename,
      header: ["Period", "Status", "Employees", "Gross", "Deductions", "Net"],
      rows: (data.runs as Array<Record<string, unknown>>).map((r) => [
        String(r.period), String(r.status), Number(r.employees), Number(r.gross), Number(r.deductions), Number(r.net),
      ]),
    }
  }

  if (type === "attrition") {
    return {
      filename,
      header: ["Section", "Bucket", "Count"],
      rows: [
        ...(data.exits as Array<{ month: string; count: number }>).map((r) => dist("exits", r.month, r.count)),
        ["summary", "active_employees", Number(data.activeEmployees)],
        ["summary", "total_exits", Number(data.totalExits)],
        ["summary", "attrition_rate_percent", Number(data.attritionRate)],
        ["summary", "avg_tenure_months", Number(data.avgTenureMonths)],
      ],
    }
  }

  if (type === "recruitment") {
    return {
      filename,
      header: ["Section", "Bucket", "Count"],
      rows: [
        ...(data.byStage as Array<{ stage: string; count: number }>).map((r) => dist("stage", r.stage, r.count)),
        ...(data.jobs as Array<{ title: string; applications: number }>).map((r) => dist("job_applications", r.title, r.applications)),
      ],
    }
  }

  throw new ApiError(422, `Unknown report type: ${type}`)
}
