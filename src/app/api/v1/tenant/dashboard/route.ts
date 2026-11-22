import { db } from "@/lib/db"
import { ok, requireTenant, route, pageParams } from "@/lib/server/api"

function daysUntilNextBirthday(dobStr: string): number | null {
  if (!dobStr) return null
  const dob = new Date(dobStr)
  if (isNaN(dob.getTime())) return null
  const now = new Date()
  let next = new Date(now.getFullYear(), dob.getMonth(), dob.getDate())
  if (next < new Date(now.getFullYear(), now.getMonth(), now.getDate())) next = new Date(now.getFullYear() + 1, dob.getMonth(), dob.getDate())
  return Math.round((next.getTime() - new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()) / 86400000)
}

function daysSinceJoining(joinStr: string): number | null {
  const j = new Date(joinStr)
  if (isNaN(j.getTime())) return null
  return Math.round((Date.now() - j.getTime()) / 86400000)
}

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "dashboard:view")
  const tid = ctx.tenant.id
  const todayStr = new Date().toISOString().slice(0, 10)

  const [totalEmployees, todayRecords, pendingLeaveList, pendingLeaves, deptCounts, jobs, appsByStage, recentActivities, nextPayrollRun, upcomingHolidays, pendingInterviews, leaveTypeRows] = await Promise.all([
    db.employee.count({ where: { tenantId: tid, deletedAt: null } }),
    db.attendanceRecord.findMany({ where: { tenantId: tid, date: todayStr } }),
    db.leaveRequest.findMany({ where: { tenantId: tid, status: "PENDING" }, include: { employee: { select: { firstName: true, lastName: true, employeeCode: true } }, leaveType: { select: { name: true, code: true } } }, orderBy: { createdAt: "asc" } }),
    db.leaveRequest.count({ where: { tenantId: tid, status: "PENDING" } }),
    db.employee.groupBy({ by: ["departmentId"], where: { tenantId: tid, deletedAt: null }, _count: { _all: true } }),
    db.jobOpening.findMany({ where: { tenantId: tid } }),
    db.application.groupBy({ by: ["stage"], where: { tenantId: tid }, _count: { _all: true } }),
    db.tenantAuditLog.findMany({ where: { tenantId: tid }, orderBy: { createdAt: "desc" }, take: 8 }),
    db.payrollRun.findFirst({ where: { tenantId: tid, period: new Date().toISOString().slice(0, 7) } }),
    db.holiday.findMany({ where: { tenantId: tid, date: { gte: todayStr } }, orderBy: { date: "asc" }, take: 4 }),
    db.interview.count({ where: { tenantId: tid, status: "SCHEDULED" } }),
    db.leaveType.findMany({ where: { tenantId: tid }, orderBy: { createdAt: "asc" } }),
  ])

  const present = todayRecords.filter((r) => r.status === "PRESENT" || r.status === "LATE" || r.status === "HALF_DAY").length
  const onLeave = todayRecords.filter((r) => r.status === "LEAVE").length
  const absent = todayRecords.filter((r) => r.status === "ABSENT").length
  const notMarked = Math.max(0, totalEmployees - todayRecords.length)

  // attendance rate over last 14 days (workdays only)
  const recent = await db.attendanceRecord.findMany({ where: { tenantId: tid, date: { gte: new Date(Date.now() - 14 * 86400000).toISOString().slice(0, 10) } } })
  const marked = recent.filter((r) => r.status !== "WEEKEND" && r.status !== "HOLIDAY")
  const presentCount = marked.filter((r) => r.status !== "ABSENT").length
  const attendanceRate = marked.length > 0 ? Math.round((presentCount / marked.length) * 100) : 0

  // birthdays & anniversaries within 14 days
  const employees = await db.employee.findMany({ where: { tenantId: tid, deletedAt: null, employmentStatus: { not: "EXITED" } }, select: { id: true, firstName: true, lastName: true, employeeCode: true, dob: true, joiningDate: true, departmentId: true } })
  const depts = await db.department.findMany({ where: { tenantId: tid } })
  const deptMap = new Map(depts.map((dd) => [dd.id, dd.name]))
  const birthdays = employees
    .map((e) => ({ e, days: daysUntilNextBirthday(e.dob || "") }))
    .filter((x) => x.days !== null && x.days <= 14)
    .sort((a, b) => a.days! - b.days!)
    .slice(0, 6)
    .map((x) => ({ id: x.e.id, name: `${x.e.firstName} ${x.e.lastName}`, code: x.e.employeeCode, date: x.e.dob, inDays: x.days, department: x.e.departmentId ? deptMap.get(x.e.departmentId) : null }))
  const anniversaries = employees
    .map((e) => {
      const since = daysSinceJoining(e.joiningDate)
      if (since === null || since < 330) return null
      const years = Math.floor(since / 365)
      const dob = new Date(e.joiningDate)
      const next = new Date(dob)
      next.setFullYear(new Date().getFullYear() + (new Date(dob) > new Date() ? 0 : 1))
      const inDays = Math.round((next.getTime() - Date.now()) / 86400000)
      return inDays <= 14 && inDays >= 0 ? { id: e.id, name: `${e.firstName} ${e.lastName}`, code: e.employeeCode, date: e.joiningDate, years, inDays } : null
    })
    .filter(Boolean)
    .slice(0, 6)

  const deptStats = depts.map((dd) => ({
    id: dd.id, name: dd.name,
    count: deptCounts.find((c) => c.departmentId === dd.id)?._count._all || 0,
  }))

  const stageBreakup = appsByStage.map((s) => ({ stage: s.stage, count: s._count._all }))
  const openJobs = jobs.filter((j) => j.status === "OPEN").length
  const canSeeLeaveApprovals = ctx.user.role !== "EMPLOYEE"
  const isPayrollStaff = ["OWNER", "HR_ADMIN", "PAYROLL_ADMIN", "HR_MANAGER"].includes(ctx.user.role)

  void pageParams
  return ok({
    org: { name: ctx.tenant.name, slug: ctx.tenant.slug },
    today: { date: todayStr, present, absent, onLeave, notMarked, total: totalEmployees, attendanceRate },
    pendingApprovals: { leaves: canSeeLeaveApprovals ? pendingLeaves : 0, interviews: canSeeLeaveApprovals ? pendingInterviews : 0 },
    pendingLeaveRequests: canSeeLeaveApprovals ? pendingLeaveList.slice(0, 5) : [],
    birthdays, anniversaries, deptStats,
    recruitment: canSeeLeaveApprovals ? { openJobs, totalJobs: jobs.length, stageBreakup } : null,
    payroll: isPayrollStaff && nextPayrollRun ? { period: nextPayrollRun.period, status: nextPayrollRun.status, totalNet: nextPayrollRun.totalNet } : null,
    upcomingHolidays,
    recentActivities: canSeeLeaveApprovals ? recentActivities.map((a) => ({ ...a, meta: a.meta ? JSON.parse(a.meta) : null })) : [],
    leaveTypes: leaveTypeRows,
  })
})
