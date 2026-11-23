import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers } from "@/lib/server/api"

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
    if (!isOwn && !canApprove(ctx)) throw new ApiError(403, "You can only cancel your own leave requests")
    if (request.status !== "PENDING" && request.status !== "APPROVED") throw new ApiError(409, "Only pending or approved requests can be cancelled")
    await db.leaveRequest.update({ where: { id }, data: { status: "CANCELLED", decisionNote: body.note || null, decidedAt: new Date(), approverId: ctx.user.employeeId } })
    if (request.status === "APPROVED") {
      await db.leaveBalance.updateMany({ where: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year: new Date(request.startDate).getFullYear() }, data: { used: { decrement: request.days } } })
      await db.attendanceRecord.deleteMany({ where: { tenantId: tid, employeeId: request.employeeId, date: { gte: request.startDate, lte: request.endDate }, status: "LEAVE", note: { contains: "leave" } } })
    }
    await auditTenant(tid, ctx.user, "leave.cancelled", { entityType: "LeaveRequest", entityId: id })
    return ok({ ok: true, message: "Leave request cancelled." })
  }

  if (!canApprove(ctx)) throw new ApiError(403, "You do not have permission to approve leave requests", "NO_PERMISSION")
  if (request.status !== "PENDING") throw new ApiError(409, `This request is already ${request.status.toLowerCase()}`)

  // Separation of Duties (SoD): Prevent approving own leave request
  if (body.action === "approve" && ctx.user.employeeId && ctx.user.employeeId === request.employeeId && ctx.user.role !== "OWNER") {
    throw new ApiError(403, "You cannot approve your own leave request. It must be approved by another administrator.", "SELF_APPROVAL_FORBIDDEN")
  }

  if (body.action === "approve") {
    await db.leaveRequest.update({ where: { id }, data: { status: "APPROVED", approverId: ctx.user.employeeId, decisionNote: body.note || null, decidedAt: new Date() } })
    // consume balance
    const year = new Date(request.startDate).getFullYear()
    const balance = await db.leaveBalance.findFirst({ where: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year } })
    if (balance) {
      await db.leaveBalance.update({ where: { id: balance.id }, data: { used: { increment: request.days } } })
    } else {
      await db.leaveBalance.create({ data: { tenantId: tid, employeeId: request.employeeId, leaveTypeId: request.leaveTypeId, year, entitled: 0, used: request.days } })
    }
    // mark attendance LEAVE for the range
    for (let dt = new Date(request.startDate); dt <= new Date(request.endDate); dt.setDate(dt.getDate() + 1)) {
      const day = dt.toISOString().slice(0, 10)
      const dow = dt.getDay()
      if (dow === 0 || dow === 6) continue
      await db.attendanceRecord.upsert({
        where: { tenantId_employeeId_date: { tenantId: tid, employeeId: request.employeeId, date: day } },
        create: { tenantId: tid, employeeId: request.employeeId, date: day, status: "LEAVE", note: `Approved leave: ${request.leaveType.name}` },
        update: { status: "LEAVE", note: `Approved leave: ${request.leaveType.name}`, correctedBy: ctx.user.email },
      })
    }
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
  await db.leaveRequest.update({ where: { id }, data: { status: "REJECTED", approverId: ctx.user.employeeId, decisionNote: body.note || null, decidedAt: new Date() } })
  await notifyTenantUsers(tid, {
    toEmails: [request.employee.email || ""].filter(Boolean),
    title: "Leave request rejected",
    body: `Your ${request.leaveType.name} request was rejected.${body.note ? ` Note: ${body.note}` : ""}`,
    kind: "ERROR",
  })
  await auditTenant(tid, ctx.user, "leave.rejected", { entityType: "LeaveRequest", entityId: id, meta: { employee: request.employee.employeeCode } })
  return ok({ ok: true, message: "Leave request rejected." })
})

function canApprove(ctx: { user: { role: string } }): boolean {
  return ["OWNER", "HR_ADMIN", "HR_MANAGER", "DEPT_MANAGER", "TEAM_LEAD"].includes(ctx.user.role)
}
