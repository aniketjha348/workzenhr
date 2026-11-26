import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route } from "@/lib/server/api"
import { localNow } from "@/lib/time-ist"
import { leaveYearFor } from "@/lib/leave-year"

// Employee Self-Service dashboard aggregate (role: any with employee profile)
export const GET = route(async (req) => {
  const ctx = await requireTenant(req)
  const tid = ctx.tenant.id
  if (!ctx.user.employeeId) throw new ApiError(404, "Your account is not linked to an employee record", "NO_EMPLOYEE_PROFILE")
  const empId = ctx.user.employeeId
  const todayStr = localNow(ctx.tenant.timezone).date
  const [ty, tm, td] = todayStr.split("-").map(Number)
  const thirtyDaysAgo = new Date(Date.UTC(ty, tm - 1, td - 30)).toISOString().slice(0, 10)
  const monthStart = todayStr.slice(0, 8) + "01"
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const leaveSettings = settingsRow ? (JSON.parse(settingsRow.data) as { fiscalYearStart?: string }) : null
  const leaveYear = leaveYearFor(todayStr, leaveSettings?.fiscalYearStart)

  const [employee, todayRecord, monthRecords, calendarDays, balances, myRequests, payslips, announcements, holidays, goals, reviews, documents] = await Promise.all([
    db.employee.findFirst({ where: { id: empId, tenantId: tid, deletedAt: null }, include: { department: { select: { name: true } }, designation: { select: { title: true } }, manager: { select: { firstName: true, lastName: true } } } }),
    db.attendanceRecord.findUnique({ where: { tenantId_employeeId_date: { tenantId: tid, employeeId: empId, date: todayStr } } }),
    db.attendanceRecord.findMany({ where: { tenantId: tid, employeeId: empId, date: { gte: thirtyDaysAgo } }, orderBy: { date: "desc" } }),
    db.attendanceRecord.findMany({ where: { tenantId: tid, employeeId: empId, date: { gte: monthStart } }, orderBy: { date: "asc" }, select: { date: true, status: true } }),
    db.leaveBalance.findMany({ where: { tenantId: tid, employeeId: empId, year: leaveYear }, include: { leaveType: { select: { name: true, code: true } } } }),
    db.leaveRequest.findMany({ where: { tenantId: tid, employeeId: empId }, orderBy: { createdAt: "desc" }, take: 6, include: { leaveType: { select: { name: true, code: true } } } }),
    db.payslip.findMany({
      where: { tenantId: tid, employeeId: empId, payrollRun: { status: "PAID" } },
      orderBy: { generatedAt: "desc" },
      take: 6,
      include: { payrollRun: { select: { period: true, status: true } } },
    }),
    db.announcement.findMany({ where: { tenantId: tid, publishedAt: { not: null } }, orderBy: { publishedAt: "desc" }, take: 5 }),
    db.holiday.findMany({ where: { tenantId: tid, date: { gte: todayStr } }, orderBy: { date: "asc" }, take: 5 }),
    db.goal.findMany({ where: { tenantId: tid, employeeId: empId }, orderBy: { updatedAt: "desc" }, take: 5 }),
    db.performanceReview.findMany({ where: { tenantId: tid, employeeId: empId }, orderBy: { createdAt: "desc" }, take: 3 }),
    db.documentFile.findMany({ where: { tenantId: tid, OR: [{ employeeId: empId, accessLevel: "SELF" }, { employeeId: null, accessLevel: "SELF" }] }, orderBy: { createdAt: "desc" }, take: 6 })
  ])
  if (!employee) throw new ApiError(404, "Employee profile not found")

  const presentDays = monthRecords.filter((r) => r.status === "PRESENT" || r.status === "LATE").length
  const myAnnouncements = announcements.filter((a) => a.audience === "ALL" || (employee.departmentId && a.departmentId === employee.departmentId))

  return ok({
    employee: { ...employee, emergencyContact: employee.emergencyContact ? JSON.parse(employee.emergencyContact) : null, assets: employee.assets ? JSON.parse(employee.assets) : [] },
    todayAttendance: todayRecord,
    attendanceThisMonth: {
      present: presentDays,
      absent: monthRecords.filter((r) => r.status === "ABSENT").length,
      leave: monthRecords.filter((r) => r.status === "LEAVE").length,
      late: monthRecords.filter((r) => r.status === "LATE").length,
      halfDay: monthRecords.filter((r) => r.status === "HALF_DAY").length,
    },
    attendanceDays: calendarDays,
    balances,
    leaveRequests: myRequests,
    payslips,
    announcements: myAnnouncements,
    upcomingHolidays: holidays,
    goals, reviews, documents,
  })
})
