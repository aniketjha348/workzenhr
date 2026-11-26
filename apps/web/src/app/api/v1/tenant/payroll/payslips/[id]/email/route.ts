import { PAYROLL_STAFF_ROLES } from "@/lib/roles"
import { z } from "zod"
import { ApiError, requireTenant, route, parseBody, auditTenant, ok } from "@/lib/server/api"
import { loadPayslipForViewer } from "@/lib/server/payslip"
import { buildPayslipPdf, payslipToPdfData } from "@/lib/server/payslip-pdf"
import { sendTransactionalEmail } from "@/lib/server/mailer"

const schema = z.object({
  /** Optional override — payroll staff may email a payslip to another address. */
  to: z.string().email().optional(),
})

/**
 * Email one payslip as a PDF attachment. Same access rules as the download:
 * payroll staff for anyone, employees only their own published payslip.
 */
export const POST = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:self:read")
  const { id } = await params
  const body = await parseBody(req, schema)
  const payslip = await loadPayslipForViewer(ctx, ctx.tenant.id, id)

  const isStaff = PAYROLL_STAFF_ROLES.has(ctx.user.role)
  const to = body.to && isStaff ? body.to : payslip.employee.email
  if (!to) throw new ApiError(422, "This employee has no email address on file", "NO_EMPLOYEE_EMAIL")

  const pdf = await buildPayslipPdf(payslipToPdfData(payslip, ctx.tenant.name))
  const result = await sendTransactionalEmail({
    to,
    subject: `Payslip for ${payslip.payrollRun.period} — ${ctx.tenant.name}`,
    text: `Hi ${payslip.employee.firstName},\n\nYour payslip for ${payslip.payrollRun.period} is attached (net pay Rs. ${new Intl.NumberFormat("en-IN").format(Math.round(payslip.netPay))}).\n\nThis is a computer-generated payslip and does not require a signature.\n\n— ${ctx.tenant.name}`,
    attachments: [{ filename: `payslip-${payslip.employee.employeeCode}-${payslip.payrollRun.period}.pdf`, content: Buffer.from(pdf) }],
  })
  if (!result.ok) {
    throw new ApiError(503, result.error || "Email delivery failed", result.skipped ? "EMAIL_NOT_CONFIGURED" : "EMAIL_FAILED")
  }

  await auditTenant(ctx.tenant.id, ctx.user, "payslip.emailed", {
    entityType: "Payslip",
    entityId: payslip.id,
    meta: { to, period: payslip.payrollRun.period, employee: payslip.employee.employeeCode },
  })
  return ok({ ok: true, message: `Payslip emailed to ${to}.` })
})
