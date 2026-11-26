import { PAYROLL_STAFF_ROLES } from "@/lib/roles"
import { readJson } from "@/lib/server/json"
import { db } from "@/lib/db"
import { ok, requireTenant, route } from "@/lib/server/api"
import { can } from "@/lib/rbac"
import { localNow } from "@/lib/time-ist"

const ACTIVE_STATUSES = ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] as const

function daysUntilNextBirthday(dobStr: string, todayStr: string): number | null {
  if (!dobStr) return null
  const dob = new Date(dobStr)
  if (Number.isNaN(dob.getTime())) return null
  const base = new Date(`${todayStr}T00:00:00Z`)
  let next = new Date(Date.UTC(base.getUTCFullYear(), dob.getUTCMonth(), dob.getUTCDate()))
  if (next < base) next = new Date(Date.UTC(base.getUTCFullYear() + 1, dob.getUTCMonth(), dob.getUTCDate()))
  return Math.round((next.getTime() - base.getTime()) / 86_400_000)
}

function daysSinceJoining(joinStr: string): number | null {
  const joined = new Date(joinStr)
  if (Number.isNaN(joined.getTime())) return null
  return Math.round((Date.now() - joined.getTime()) / 86_400_000)
}

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "dashboard:view")
  const tid = ctx.tenant.id
  // "Today" must be the workspace's today, not the server's UTC date.
  const local = localNow(ctx.tenant.timezone)
  const todayStr = local.date
  const monthStr = todayStr.slice(0, 7)
  const rateFrom = new Date(Date.parse(`${todayStr}T00:00:00Z`) - 13 * 86_400_000).toISOString().slice(0, 10)

  const [activeEmployees, todayRecords, pendingLeaveList, pendingLeaves, deptCounts, jobs, appsByStage, recentActivities, nextPayrollRun, upcomingHolidays, pendingInterviews, leaveTypeRows, recent] = await Promise.all([
    db.employee.findMany({
      where: { tenantId: tid, deletedAt: null, employmentStatus: { in: [...ACTIVE_STATUSES] } },
      select: { id: true },
    }),
    db.attendanceRecord.findMany({ where: { tenantId: tid, date: todayStr } }),
    db.leaveRequest.findMany({ where: { tenantId: tid, status: "PENDING" }, include: { employee: { select: { firstName: true, lastName: true, employeeCode: true } }, leaveType: { select: { name: true, code: true } } }, orderBy: { createdAt: "asc" } }),
    db.leaveRequest.count({ where: { tenantId: tid, status: "PENDING" } }),
    db.employee.groupBy({ by: ["departmentId"], where: { tenantId: tid, deletedAt: null, employmentStatus: { in: [...ACTIVE_STATUSES] } }, _count: { _all: true } }),
    db.jobOpening.findMany({ where: { tenantId: tid } }),
    db.application.groupBy({ by: ["stage"], where: { tenantId: tid }, _count: { _all: true } }),
    db.tenantAuditLog.findMany({ where: { tenantId: tid }, orderBy: { createdAt: "desc" }, take: 8 }),
    db.payrollRun.findFirst({ where: { tenantId: tid, period: monthStr } }),
    db.holiday.findMany({ where: { tenantId: tid, date: { gte: todayStr } }, orderBy: { date: "asc" }, take: 4 }),
    db.interview.count({ where: { tenantId: tid, status: "SCHEDULED" } }),
    db.leaveType.findMany({ where: { tenantId: tid }, orderBy: { createdAt: "asc" } }),
    db.attendanceRecord.findMany({ where: { tenantId: tid, date: { gte: rateFrom, lte: todayStr } } }),
  ])

  const activeIds = new Set(activeEmployees.map((employee) => employee.id))
  const totalEmployees = activeIds.size
  const activeToday = todayRecords.filter((record) => activeIds.has(record.employeeId))

  const present = activeToday.filter((r) => r.status === "PRESENT" || r.status === "LATE" || r.status === "HALF_DAY").length
  const onLeave = activeToday.filter((r) => r.status === "LEAVE").length
  const absent = activeToday.filter((r) => r.status === "ABSENT").length
  const notMarked = Math.max(0, totalEmployees - activeToday.length)

  // Attendance rate over the last 14 days: present days ÷ marked working days.
  // Leave and absence both count as not attended; weekends/holidays are excluded.
  const marked = recent.filter((r) => activeIds.has(r.employeeId) && r.status !== "WEEKEND" && r.status !== "HOLIDAY")
  const attended = marked.filter((r) => r.status === "PRESENT" || r.status === "LATE" || r.status === "HALF_DAY").length
  const attendanceRate = marked.length > 0 ? Math.round((attended / marked.length) * 100) : 0

  const employees = await db.employee.findMany({
    where: { tenantId: tid, deletedAt: null, employmentStatus: { notIn: ["EXITED", "TERMINATED"] } },
    select: { id: true, firstName: true, lastName: true, employeeCode: true, dob: true, joiningDate: true, departmentId: true },
  })
  const depts = await db.department.findMany({ where: { tenantId: tid } })
  const deptMap = new Map(depts.map((department) => [department.id, department.name]))
  // All birthday/anniversary math runs on date-only UTC values so a server in
  // UTC and an employee in IST cannot disagree about "today".
  const todayMidnight = new Date(`${todayStr}T00:00:00Z`)

  const birthdays = employees
    .map((employee) => ({ employee, days: daysUntilNextBirthday(employee.dob || "", todayStr) }))
    .filter((row) => row.days !== null && row.days <= 14)
    .sort((a, b) => (a.days as number) - (b.days as number))
    .slice(0, 6)
    .map((row) => ({
      id: row.employee.id,
      name: `${row.employee.firstName} ${row.employee.lastName}`,
      code: row.employee.employeeCode,
      date: row.employee.dob,
      inDays: row.days,
      department: row.employee.departmentId ? deptMap.get(row.employee.departmentId) : null,
    }))

  const anniversaries = employees
    .map((employee) => {
      const since = daysSinceJoining(employee.joiningDate)
      if (since === null || since < 330) return null
      const joined = new Date(employee.joiningDate)
      // Next anniversary of the joining date (this year or next).
      const next = new Date(Date.UTC(todayMidnight.getUTCFullYear(), joined.getUTCMonth(), joined.getUTCDate()))
      if (Number.isNaN(next.getTime())) return null
      if (next < todayMidnight) next.setUTCFullYear(todayMidnight.getUTCFullYear() + 1)
      const inDays = Math.round((next.getTime() - todayMidnight.getTime()) / 86_400_000)
      if (inDays < 0 || inDays > 14) return null
      return {
        id: employee.id,
        name: `${employee.firstName} ${employee.lastName}`,
        code: employee.employeeCode,
        date: employee.joiningDate,
        years: next.getUTCFullYear() - joined.getUTCFullYear(),
        inDays,
      }
    })
    .filter((row): row is NonNullable<typeof row> => Boolean(row))
    .slice(0, 6)

  const deptStats = depts.map((department) => ({
    id: department.id,
    name: department.name,
    count: deptCounts.find((count) => count.departmentId === department.id)?._count._all || 0,
  }))

  const stageBreakup = appsByStage.map((stage) => ({ stage: stage.stage, count: stage._count._all }))
  const openJobs = jobs.filter((job) => job.status === "OPEN").length
  const canSeeLeaveApprovals = can(ctx.user.role, "leave:approve")
  const canSeeRecruitment = can(ctx.user.role, "recruitment:read")
  const canSeeAudit = can(ctx.user.role, "audit:read")
  const isPayrollStaff = PAYROLL_STAFF_ROLES.has(ctx.user.role)

  return ok({
    org: { name: ctx.tenant.name, slug: ctx.tenant.slug },
    today: { date: todayStr, present, absent, onLeave, notMarked, total: totalEmployees, attendanceRate, isWeekend: local.day === 0 || local.day === 6 },
    pendingApprovals: { leaves: canSeeLeaveApprovals ? pendingLeaves : 0, interviews: canSeeRecruitment ? pendingInterviews : 0 },
    pendingLeaveRequests: canSeeLeaveApprovals ? pendingLeaveList.slice(0, 5) : [],
    birthdays,
    anniversaries,
    deptStats,
    recruitment: canSeeRecruitment ? { openJobs, totalJobs: jobs.length, stageBreakup } : null,
    payroll: isPayrollStaff && nextPayrollRun ? { period: nextPayrollRun.period, status: nextPayrollRun.status, totalNet: nextPayrollRun.totalNet } : null,
    upcomingHolidays,
    recentActivities: canSeeAudit ? recentActivities.map((activity) => ({ ...activity, meta: readJson<Record<string, unknown> | null>(activity.meta, null) })) : [],
    leaveTypes: leaveTypeRows,
  })
})
