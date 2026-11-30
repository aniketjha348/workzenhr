import { PAYROLL_APPROVER_ROLES, PAYROLL_CONTROL_ROLES } from "@/lib/roles"
import { validatePayRunRows } from "@/lib/payroll-engine/validators"
import { readJson, readJsonArray } from "@/lib/server/json"
import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, notifyTenantUsers, assertPayrollStaff, assertPlanModule } from "@/lib/server/api"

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
  return ok({ run, payslips: payslips.map((p) => ({ ...p, earnings: readJsonArray<Record<string, unknown>>(p.earnings), deductions: readJsonArray<Record<string, unknown>>(p.deductions), taxBreakup: readJson<Record<string, unknown>>(p.taxBreakup, {}) })) })
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  await assertPlanModule(ctx, "payroll")
  const { id } = await params
  const tid = ctx.tenant.id
  const body = await parseBody(req, patchSchema)
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")

  if (body.action === "approve") {
    // APPROVE is OWNER-only separation of duties (payroll admin prepares, owner approves)
    if (!PAYROLL_APPROVER_ROLES.has(ctx.user.role)) throw new ApiError(403, "Only the Organization Owner or HR Admin can approve payroll")
    if (run.status !== "DRAFT") throw new ApiError(409, `Only draft runs can be approved (current: ${run.status})`)
    // A queued run is DRAFT and empty until its worker job finishes. Approving it
    // would freeze numbers that do not exist yet and let the job overwrite an
    // approved payroll later.
    const payslipCount = await db.payslip.count({ where: { payrollRunId: id, tenantId: tid } })
    if (payslipCount === 0) {
      throw new ApiError(
        409,
        "This run has no payslips yet — it is still being processed. Check again once the payslip count is filled in.",
        "RUN_NOT_READY",
      )
    }
    if (run.employeeCount !== payslipCount) {
      throw new ApiError(409, "Payslip count does not match the run totals — refresh and try again", "RUN_INCONSISTENT")
    }
    // Approval must bind to an exact, immutable revision. A run without an
    // approved revision cannot be silently approved from mutable payslips.
    const approvedRevision = await db.payrollRevision.findFirst({
      where: { tenantId: tid, payrollRunId: id, status: "APPROVED" },
      orderBy: { version: "desc" },
    })
    if (!approvedRevision) {
      throw new ApiError(409, "Submit and obtain reviewer approval before final approval", "REVIEW_REQUIRED")
    }
    // Pre-lock validation: negative net, missing PAN/UAN/bank or >20% variance
    // must be resolved before payroll is locked and paid.
    const validationRows = await db.payslip.findMany({
      where: { tenantId: tid, payrollRunId: id },
      include: { employee: { select: { employeeCode: true, pan: true, uan: true, bankAccountNumber: true, bankIfsc: true } } },
    })
    const blockers = validatePayRunRows(validationRows.map((p) => ({
      employeeId: p.employeeId,
      employeeCode: p.employee.employeeCode,
      netPay: p.netPay,
      pan: p.employee.pan,
      uan: p.employee.uan,
      bankAccountNumber: p.employee.bankAccountNumber,
      bankIfsc: p.employee.bankIfsc,
    }))).filter((f) => f.blocking)
    if (blockers.length > 0) {
      throw new ApiError(409, `Resolve ${blockers.length} payroll validation issue(s) before locking`, "VALIDATION_BLOCKED")
    }
    const updated = await db.payrollRun.updateMany({ where: { id, tenantId: tid, status: "DRAFT" }, data: { status: "LOCKED", approvedBy: ctx.user.email, approvedAt: new Date() } })
    if (updated.count !== 1) throw new ApiError(409, "Payroll run state changed; refresh and try again")
    await notifyTenantUsers(tid, { toRoles: ["OWNER", "PAYROLL_ADMIN"], title: "Payroll approved", body: `Payroll for ${run.period} was approved by ${ctx.user.name}.`, kind: "SUCCESS" })
    await db.payrollRevision.updateMany({
      where: { id: approvedRevision.id, tenantId: tid, status: "APPROVED" },
      data: { status: "LOCKED", lockedAt: new Date() },
    })
    await auditTenant(tid, ctx.user, "payroll.approved", { entityType: "PayrollRun", entityId: id, meta: { period: run.period, revisionId: approvedRevision.id, hash: approvedRevision.snapshotHash } })
    return ok({ ok: true, message: `Payroll for ${run.period} approved.` })
  }
  if (body.action === "pay") {
    if (!PAYROLL_APPROVER_ROLES.has(ctx.user.role)) throw new ApiError(403, "Only the Organization Owner or HR Admin can mark payroll as paid")
    if (run.status !== "LOCKED") throw new ApiError(409, "Lock the run before marking it paid")
    const updated = await db.payrollRun.updateMany({ where: { id, tenantId: tid, status: "LOCKED" }, data: { status: "PAID", paidAt: new Date() } })
    if (updated.count !== 1) throw new ApiError(409, "Payroll run state changed; refresh and try again")
    await notifyTenantUsers(tid, { title: "Payslips published", body: `Payslips for ${run.period} are now available in ESS → Payslips.`, kind: "SUCCESS" })
    await auditTenant(tid, ctx.user, "payroll.paid", { entityType: "PayrollRun", entityId: id, meta: { period: run.period, net: run.totalNet } })
    return ok({ ok: true, message: `Payroll for ${run.period} marked as paid — payslips published to employees.` })
  }
  // cancel — destructive (deletes payslips) so restrict to payroll staff explicitly
  if (!PAYROLL_CONTROL_ROLES.has(ctx.user.role)) {
    throw new ApiError(403, "Only payroll administrators can cancel a payroll run", "FORBIDDEN")
  }
  if (run.status === "PAID") throw new ApiError(409, "Paid runs cannot be cancelled")
  const lockedRevision = await db.payrollRevision.findFirst({ where: { tenantId: tid, payrollRunId: id, status: "LOCKED" } })
  if (lockedRevision) throw new ApiError(409, "Approved payroll revisions are locked and cannot be cancelled", "REVISION_LOCKED")
  // Cancel only removes UNPUBLISHED payslips (PAID runs are immutable above).
  // Atomic: run status + payslip cleanup commit together, no partial state.
  await db.$transaction(async (tx) => {
    const updated = await tx.payrollRun.updateMany({ where: { id, tenantId: tid, status: { in: ["DRAFT", "IN_REVIEW", "APPROVED", "LOCKED"] } }, data: { status: "CANCELLED" } })
    if (updated.count !== 1) throw new ApiError(409, "Payroll run state changed; refresh and try again")
    await tx.payslip.deleteMany({ where: { payrollRunId: id, tenantId: tid } })
  })
  await auditTenant(tid, ctx.user, "payroll.cancelled", { entityType: "PayrollRun", entityId: id, meta: { period: run.period } })
  return ok({ ok: true, message: `Payroll run for ${run.period} cancelled.` })
})
