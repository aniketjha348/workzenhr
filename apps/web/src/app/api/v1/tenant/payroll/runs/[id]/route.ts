import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers, assertPayrollStaff } from "@/lib/server/api"

const patchSchema = z.object({ action: z.enum(["approve", "pay", "cancel"]) })

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  const payslips = await db.payslip.findMany({
    where: { payrollRunId: id, tenantId: tid },
    include: { employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } } } },
    orderBy: [{ employee: { employeeCode: "asc" } }],
  })
  return ok({ run, payslips: payslips.map((p) => ({ ...p, earnings: JSON.parse(p.earnings), deductions: JSON.parse(p.deductions), taxBreakup: JSON.parse(p.taxBreakup) })) })
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id
  const body = await parseBody(req, patchSchema)
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")

  if (body.action === "approve") {
    // APPROVE is OWNER-only separation of duties (payroll admin prepares, owner approves)
    if (!["OWNER", "HR_ADMIN"].includes(ctx.user.role)) throw new ApiError(403, "Only the Organization Owner or HR Admin can approve payroll")
    if (run.status !== "DRAFT") throw new ApiError(409, `Only draft runs can be approved (current: ${run.status})`)
    await db.payrollRun.update({ where: { id }, data: { status: "APPROVED", approvedBy: ctx.user.email, approvedAt: new Date() } })
    await notifyTenantUsers(tid, { toRoles: ["OWNER", "PAYROLL_ADMIN"], title: "Payroll approved", body: `Payroll for ${run.period} was approved by ${ctx.user.name}.`, kind: "SUCCESS" })
    await auditTenant(tid, ctx.user, "payroll.approved", { entityType: "PayrollRun", entityId: id, meta: { period: run.period } })
    return ok({ ok: true, message: `Payroll for ${run.period} approved.` })
  }
  if (body.action === "pay") {
    if (!["OWNER", "HR_ADMIN"].includes(ctx.user.role)) throw new ApiError(403, "Only the Organization Owner or HR Admin can mark payroll as paid")
    if (run.status !== "APPROVED") throw new ApiError(409, "Approve the run before marking it paid")
    await db.payrollRun.update({ where: { id }, data: { status: "PAID", paidAt: new Date() } })
    await notifyTenantUsers(tid, { title: "Payslips published", body: `Payslips for ${run.period} are now available in ESS → Payslips.`, kind: "SUCCESS" })
    await auditTenant(tid, ctx.user, "payroll.paid", { entityType: "PayrollRun", entityId: id, meta: { period: run.period, net: run.totalNet } })
    return ok({ ok: true, message: `Payroll for ${run.period} marked as paid — payslips published to employees.` })
  }
  // cancel — destructive (deletes payslips) so restrict to payroll staff explicitly
  if (!["OWNER", "HR_ADMIN", "PAYROLL_ADMIN"].includes(ctx.user.role)) {
    throw new ApiError(403, "Only payroll administrators can cancel a payroll run", "FORBIDDEN")
  }
  if (run.status === "PAID") throw new ApiError(409, "Paid runs cannot be cancelled")
  // Cancel only removes UNPUBLISHED payslips (PAID runs are immutable above).
  // Atomic: run status + payslip cleanup commit together, no partial state.
  await db.$transaction([
    db.payrollRun.update({ where: { id }, data: { status: "CANCELLED" } }),
    db.payslip.deleteMany({ where: { payrollRunId: id, tenantId: tid } }),
  ])
  await auditTenant(tid, ctx.user, "payroll.cancelled", { entityType: "PayrollRun", entityId: id, meta: { period: run.period } })
  return ok({ ok: true, message: `Payroll run for ${run.period} cancelled.` })
})
