import { readJson } from "@/lib/server/json"
import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers } from "@/lib/server/api"
import { canApproveLeave } from "@/lib/server/authorization"
import { leaveYearFor, proratedEntitlement } from "@/lib/leave-year"

const schema = z.object({ action: z.enum(["approve", "reject", "cancel"]), note: z.string().max(300).optional() })

const LEAVE_NOTE_PREFIX = "Approved leave:"

function eachWorkingDate(startISO: string, endISO: string, holidays: Set<string>): string[] {
  const [sy, sm, sd] = startISO.split("-").map(Number)
  const [ey, em, ed] = endISO.split("-").map(Number)
  const start = Date.UTC(sy, sm - 1, sd)
  const end = Date.UTC(ey, em - 1, ed)
  const dates: string[] = []
  for (let ts = start; ts <= end; ts += 86_400_000) {
    const dt = new Date(ts)
    const dow = dt.getUTCDay()
    if (dow === 0 || dow === 6) continue
    const day = dt.toISOString().slice(0, 10)
    if (holidays.has(day)) continue
    dates.push(day)
  }
  return dates
}

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "leave:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)
  const request = await db.leaveRequest.findFirst({ where: { id, tenantId: tid }, include: { employee: true, leaveType: true } })
  if (!request) throw new ApiError(404, "Leave request not found")

  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = settingsRow ? readJson<{ fiscalYearStart?: string }>(settingsRow?.data, {}) : null
  const year = leaveYearFor(request.startDate, settings?.fiscalYearStart)

  // permissions: employees may only cancel their OWN pending requests.
  // approve/reject require leave:approve (managers/HR/owner).
  if (body.action === "cancel") {
    const isOwn = ctx.user.employeeId === request.employeeId
    if (!isOwn && !await canApproveLeave(ctx, request.employeeId)) throw new ApiError(403, "You can only cancel your own leave requests")
    if (request.status !== "PENDING" && request.status !== "APPROVED") throw new ApiError(409, "Only pending or approved requests can be cancelled")
    await db.$transaction(async (tx) => {
      const updated = await tx.leaveRequest.updateMany({
        where: { id, tenantId: tid, status: { in: ["PENDING", "APPROVED"] } },
        data: { status: "CANCELLED", decisionNote: body.note || null, decidedAt: new Date(), approverId: ctx.user.employeeId },
      })
      if (updated.count !== 1) throw new ApiError(409, "Leave request state changed; refresh and try again")
      if (request.status === "APPROVED") {
        // Restore the balance for paid leave...
        if (request.leaveType.paid) {
          await tx.leaveBalance.updateMany({
            where: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year },
            data: { used: { decrement: request.days } },
          })
        }
        // ...and remove ONLY the attendance rows this approval created. The
        // cancelled days become unmarked (not ABSENT) so payroll does not dock
        // an employee who cancels leave and works.
        await tx.attendanceRecord.deleteMany({
          where: {
            tenantId: tid,
            employeeId: request.employeeId,
            date: { gte: request.startDate, lte: request.endDate },
            checkInAt: null,
            note: { startsWith: LEAVE_NOTE_PREFIX },
          },
        })
      }
    })
    await auditTenant(tid, ctx.user, "leave.cancelled", { entityType: "LeaveRequest", entityId: id })
    return ok({ ok: true, message: "Leave request cancelled." })
  }

  if (!await canApproveLeave(ctx, request.employeeId)) throw new ApiError(403, "You do not have permission to approve leave requests", "NO_PERMISSION")
  if (request.status !== "PENDING") throw new ApiError(409, `This request is already ${request.status.toLowerCase()}`)

  // Separation of Duties: prevent approving your own request.
  if (body.action === "approve" && ctx.user.employeeId && ctx.user.employeeId === request.employeeId && ctx.user.role !== "OWNER") {
    throw new ApiError(403, "You cannot approve your own leave request. It must be approved by another administrator.", "SELF_APPROVAL_FORBIDDEN")
  }

  if (body.action === "approve") {
    const lopPerDay = request.leaveType.paid ? 0 : request.days % 1 > 0 ? 0.5 : 1
    await db.$transaction(async (tx) => {
      const balance = await tx.leaveBalance.findFirst({ where: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year } })
      const updated = await tx.leaveRequest.updateMany({
        where: { id, tenantId: tid, status: "PENDING" },
        data: { status: "APPROVED", approverId: ctx.user.employeeId, decisionNote: body.note || null, decidedAt: new Date() },
      })
      if (updated.count !== 1) throw new ApiError(409, "Leave request state changed; refresh and try again")
      if (request.leaveType.paid) {
        if (balance) {
          const limit = (balance.entitled || 0) + (balance.carriedOver || 0) + (balance.adjustment || 0)
          const consumed = await tx.leaveBalance.updateMany({
            where: { id: balance.id, tenantId: tid, used: { lte: limit - request.days } },
            data: { used: { increment: request.days } },
          })
          if (consumed.count !== 1) throw new ApiError(409, `Insufficient ${request.leaveType.name} balance`, "INSUFFICIENT_LEAVE_BALANCE")
        } else {
          const entitled = proratedEntitlement(request.leaveType.annualDays, request.employee.joiningDate, year, settings?.fiscalYearStart)
          if (!entitled || request.days > entitled) throw new ApiError(409, `Insufficient ${request.leaveType.name} balance`, "INSUFFICIENT_LEAVE_BALANCE")
          await tx.leaveBalance.create({ data: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year, entitled, used: request.days } })
        }
      }
      const holidays = new Set((await tx.holiday.findMany({ where: { tenantId: tid, date: { gte: request.startDate, lte: request.endDate } } })).map((holiday) => holiday.date))
      const status = request.days % 1 > 0 ? "HALF_DAY" : "LEAVE"
      for (const day of eachWorkingDate(request.startDate, request.endDate, holidays)) {
        const existing = await tx.attendanceRecord.findUnique({
          where: { tenantId_employeeId_date: { tenantId: tid, employeeId: request.employeeId, date: day } },
          select: { id: true, checkInAt: true },
        })
        // Never overwrite a day the employee actually attended.
        if (existing?.checkInAt) continue
        await tx.attendanceRecord.upsert({
          where: { tenantId_employeeId_date: { tenantId: tid, employeeId: request.employeeId, date: day } },
          create: {
            tenantId: tid, employeeId: request.employeeId, date: day, status,
            note: `${LEAVE_NOTE_PREFIX} ${request.leaveType.name}`, lopDays: lopPerDay,
          },
          update: { status, note: `${LEAVE_NOTE_PREFIX} ${request.leaveType.name}`, lopDays: lopPerDay, correctedBy: ctx.user.email },
        })
      }
    })
    await notifyTenantUsers(tid, {
      toEmails: [request.employee.email || ""].filter(Boolean),
      title: "Leave approved",
      body: `Your ${request.leaveType.name} request for ${request.days} day(s) starting ${request.startDate} was approved by ${ctx.user.name}.`,
      kind: "SUCCESS",
    })
    await auditTenant(tid, ctx.user, "leave.approved", { entityType: "LeaveRequest", entityId: id, meta: { employee: request.employee.employeeCode, days: request.days, paid: request.leaveType.paid } })
    return ok({ ok: true, message: `Approved ${request.days} day(s) of ${request.leaveType.name} for ${request.employee.firstName}.` })
  }

  // reject
  const rejected = await db.leaveRequest.updateMany({ where: { id, tenantId: tid, status: "PENDING" }, data: { status: "REJECTED", approverId: ctx.user.employeeId, decisionNote: body.note || null, decidedAt: new Date() } })
  if (rejected.count !== 1) throw new ApiError(409, "Leave request state changed; refresh and try again")
  await notifyTenantUsers(tid, {
    toEmails: [request.employee.email || ""].filter(Boolean),
    title: "Leave request rejected",
    body: `Your ${request.leaveType.name} request was rejected.${body.note ? ` Note: ${body.note}` : ""}`,
    kind: "ERROR",
  })
  await auditTenant(tid, ctx.user, "leave.rejected", { entityType: "LeaveRequest", entityId: id, meta: { employee: request.employee.employeeCode } })
  return ok({ ok: true, message: "Leave request rejected." })
})
