import { db } from "@/lib/db"
import { ok, ApiError, assertPayrollReporter, requireTenant, route } from "@/lib/server/api"
import { employeeScope, ORG_ATTENDANCE_ROLES } from "@/lib/server/authorization"

/** Organization-wide workforce analytics: HR/payroll only, never team leads. */
function assertOrgReporter(ctx: { user: { role: string } }) {
  if (!["OWNER", "HR_ADMIN", "HR_MANAGER", "PAYROLL_ADMIN"].includes(ctx.user.role)) {
    throw new ApiError(403, "Organization-wide reports are restricted to HR and payroll roles", "NO_PERMISSION")
  }
}

// Reports & analytics — computed from real tenant data, never hardcoded
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "reports:read")
  const tid = ctx.tenant.id
  const type = new URL(req.url).searchParams.get("type") || "headcount"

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
    return ok({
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
    })
  }

  if (type === "attendance") {
    const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
    const from = new Date(Date.now() - 30 * 86400000).toISOString().slice(0, 10)
    const records = await db.attendanceRecord.findMany({
      where: { tenantId: tid, date: { gte: from }, ...(scope ? { employeeId: { in: scope } } : {}) },
    })
    const byStatus: Record<string, number> = {}
    for (const r of records) byStatus[r.status] = (byStatus[r.status] || 0) + 1
    const daily: { date: string; present: number; absent: number }[] = []
    for (let i = 13; i >= 0; i--) {
      const day = new Date(Date.now() - i * 86400000).toISOString().slice(0, 10)
      const recs = records.filter((r) => r.date === day)
      daily.push({ date: day.slice(5), present: recs.filter((r) => r.status === "PRESENT" || r.status === "LATE").length, absent: recs.filter((r) => r.status === "ABSENT").length })
    }
    return ok({ type, from, totalRecords: records.length, byStatus, daily, attendanceRate: records.length ? Math.round((records.filter((r) => r.status !== "ABSENT").length / records.length) * 100) : 0 })
  }

  if (type === "leave") {
    const scope = await employeeScope(ctx, ORG_ATTENDANCE_ROLES)
    const scoped = scope ? { employeeId: { in: scope } } : {}
    const [byStatus, byType, requests] = await Promise.all([
      db.leaveRequest.groupBy({ by: ["status"], where: { tenantId: tid, ...scoped }, _count: { _all: true } }),
      db.leaveRequest.groupBy({ by: ["leaveTypeId"], where: { tenantId: tid, ...scoped }, _count: { _all: true } }),
      db.leaveRequest.findMany({ where: { tenantId: tid, ...scoped }, include: { leaveType: { select: { name: true, code: true } }, employee: { select: { firstName: true, lastName: true } } }, orderBy: { createdAt: "desc" }, take: 50 }),
    ])
    const types = await db.leaveType.findMany({ where: { tenantId: tid } })
    return ok({
      type,
      byStatus: byStatus.map((r) => ({ status: r.status, count: r._count._all })),
      byType: types.map((t) => ({ name: t.name, code: t.code, count: byType.find((r) => r.leaveTypeId === t.id)?._count._all || 0 })),
      recent: requests,
    })
  }

  if (type === "payroll") {
    assertPayrollReporter(ctx)
    const runs = await db.payrollRun.findMany({ where: { tenantId: tid, status: { in: ["APPROVED", "PAID"] } }, orderBy: { period: "asc" }, take: 12 })
    return ok({
      type,
      runs: runs.map((r) => ({ period: r.period, status: r.status, employees: r.employeeCount, gross: r.totalGross, deductions: r.totalDeductions, net: r.totalNet })),
      totalPaid: runs.reduce((s, r) => s + r.totalNet, 0),
    })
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
    return ok({ type, activeEmployees: active, totalExits: exited.length, attritionRate: active + exited.length > 0 ? Math.round((exited.length / (active + exited.length)) * 1000) / 10 : 0, exits, avgTenureMonths: Math.round(avgTenureDays / 30) })
  }

  if (type === "recruitment") {
    const [byStage, jobs] = await Promise.all([
      db.application.groupBy({ by: ["stage"], where: { tenantId: tid }, _count: { _all: true } }),
      db.jobOpening.findMany({ where: { tenantId: tid }, include: { _count: { select: { applications: true } } } }),
    ])
    return ok({ type, byStage: byStage.map((r) => ({ stage: r.stage, count: r._count._all })), jobs: jobs.map((j) => ({ title: j.title, status: j.status, applications: j._count.applications })) })
  }

  throw new ApiError(422, `Unknown report type: ${type}`)
})
