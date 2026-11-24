import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers } from "@/lib/server/api"
import { canApproveLeave } from "@/lib/server/authorization"

const schema = z.object({ action: z.enum(["approve", "reject", "cancel"]), note: z.string().max(300).optional() })

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "leave:read")
  const { id } = await params
  const tid = ctx.tenant.id
  const body = await parseBody(req, schema)
  const request = await db.leaveRequest.findFirst({ where: { id, tenantId: tid }, include: { employee: true, leaveType: true } })
  if (!request) throw new ApiError(404, "Leave request not found")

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
        await tx.leaveBalance.updateMany({ where: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year: new Date(request.startDate).getFullYear() }, data: { used: { decrement: request.days } } })
        const recs = await tx.attendanceRecord.findMany({ where: { tenantId: tid, employeeId: request.employeeId, date: { gte: request.startDate, lte: request.endDate } } })
        for (const rec of recs) {
          if (rec.status !== "LEAVE" && rec.status !== "HALF_DAY") continue
          const note = (rec.note || "").startsWith("Approved leave") ? null : rec.note
          await tx.attendanceRecord.update({ where: { id: rec.id }, data: { status: "ABSENT", note } })
        }
      }
    })
    await auditTenant(tid, ctx.user, "leave.cancelled", { entityType: "LeaveRequest", entityId: id })
    return ok({ ok: true, message: "Leave request cancelled." })
  }

  if (!await canApproveLeave(ctx, request.employeeId)) throw new ApiError(403, "You do not have permission to approve leave requests", "NO_PERMISSION")
  if (request.status !== "PENDING") throw new ApiError(409, `This request is already ${request.status.toLowerCase()}`)

  // Separation of Duties (SoD): Prevent approving own leave request
  if (body.action === "approve" && ctx.user.employeeId && ctx.user.employeeId === request.employeeId && ctx.user.role !== "OWNER") {
    throw new ApiError(403, "You cannot approve your own leave request. It must be approved by another administrator.", "SELF_APPROVAL_FORBIDDEN")
  }

  if (body.action === "approve") {
    await db.$transaction(async (tx) => {
      const year = new Date(request.startDate).getFullYear()
      const balance = await tx.leaveBalance.findFirst({ where: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year } })
      const updated = await tx.leaveRequest.updateMany({
        where: { id, tenantId: tid, status: "PENDING" },
        data: { status: "APPROVED", approverId: ctx.user.employeeId, decisionNote: body.note || null, decidedAt: new Date() },
      })
      if (updated.count !== 1) throw new ApiError(409, "Leave request state changed; refresh and try again")
      if (request.leaveType.paid) {
        if (balance) {
          const limit = (balance.entitled || 0) + (balance.carriedOver || 0)
          const consumed = await tx.leaveBalance.updateMany({ where: { id: balance.id, used: { lte: limit - request.days } }, data: { used: { increment: request.days } } })
          if (consumed.count !== 1) throw new ApiError(409, `Insufficient ${request.leaveType.name} balance`, "INSUFFICIENT_LEAVE_BALANCE")
        } else {
          const leaveType = await tx.leaveType.findFirst({ where: { id: request.leaveTypeId, tenantId: tid } })
          if (!leaveType || request.days > leaveType.annualDays) throw new ApiError(409, `Insufficient ${request.leaveType.name} balance`, "INSUFFICIENT_LEAVE_BALANCE")
          await tx.leaveBalance.create({ data: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year, entitled: leaveType.annualDays, used: request.days } })
        }
      }
      const holidays = new Set((await tx.holiday.findMany({ where: { tenantId: tid, date: { gte: request.startDate, lte: request.endDate } } })).map((holiday) => holiday.date))
      const status = request.days % 1 > 0 ? "HALF_DAY" : "LEAVE"
      for (let dt = new Date(request.startDate); dt <= new Date(request.endDate); dt.setDate(dt.getDate() + 1)) {
        const day = dt.toISOString().slice(0, 10)
        const dow = dt.getDay()
        if (dow === 0 || dow === 6 || holidays.has(day)) continue
        await tx.attendanceRecord.upsert({
          where: { tenantId_employeeId_date: { tenantId: tid, employeeId: request.employeeId, date: day } },
          create: { tenantId: tid, employeeId: request.employeeId, date: day, status, note: `Approved leave: ${request.leaveType.name}` },
          update: { status, note: `Approved leave: ${request.leaveType.name}`, correctedBy: ctx.user.email },
        })
      }
    })
    await notifyTenantUsers(tid, {
      toEmails: [request.employee.email || ""].filter(Boolean),
      title: "Leave approved",
      body: `Your ${request.leaveType.name} request for ${request.days} day(s) starting ${request.startDate} was approved by ${ctx.user.name}.`,
      kind: "SUCCESS",
    })
    await auditTenant(tid, ctx.user, "leave.approved", { entityType: "LeaveRequest", entityId: id, meta: { employee: request.employee.employeeCode, days: request.days } })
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
