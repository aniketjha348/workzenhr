import { db } from "@/lib/db"
import { ApiError, requireTenant, route, auditTenant, ok } from "@/lib/server/api"
import { assertPayrollStaff } from "@/lib/server/payslip"
import { buildPayslipPdf, payslipToPdfData } from "@/lib/server/payslip-pdf"
import { sendTransactionalEmail } from "@/lib/server/mailer"

const MAX_BULK_EMAILS = 200

/**
 * Email every payslip of a PAID payroll run to its employee as a PDF
 * attachment. Payroll-staff only. Returns a per-send summary; individual
 * failures (missing email, SMTP reject) never abort the batch.
 */
export const POST = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id

  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  if (run.status !== "PAID") throw new ApiError(409, "Payslips can only be emailed after the run is marked paid", "RUN_NOT_PAID")

  const payslips = await db.payslip.findMany({
    where: { payrollRunId: id, tenantId: tid },
    include: {
      employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, email: true, pan: true, uan: true, bankAccountNumber: true, bankIfsc: true, bankName: true, department: { select: { name: true } }, designation: { select: { title: true } }, joiningDate: true } },
      payrollRun: { select: { period: true, status: true } },
    },
    orderBy: { employee: { employeeCode: "asc" } },
    take: MAX_BULK_EMAILS,
  })
  if (payslips.length === 0) throw new ApiError(404, "No payslips in this run", "NO_PAYSLIPS")

  let sent = 0
  const failed: Array<{ employeeCode: string; reason: string }> = []
  const skipped: string[] = []
  for (const payslip of payslips) {
    if (!payslip.employee.email) {
      skipped.push(payslip.employee.employeeCode)
      continue
    }
    try {
      const pdf = await buildPayslipPdf(payslipToPdfData(payslip, ctx.tenant.name))
      const result = await sendTransactionalEmail({
        to: payslip.employee.email,
        subject: `Payslip for ${run.period} — ${ctx.tenant.name}`,
        text: `Hi ${payslip.employee.firstName},\n\nYour payslip for ${run.period} is attached (net pay Rs. ${new Intl.NumberFormat("en-IN").format(Math.round(payslip.netPay))}).\n\nThis is a computer-generated payslip and does not require a signature.\n\n— ${ctx.tenant.name}`,
        attachments: [{ filename: `payslip-${payslip.employee.employeeCode}-${run.period}.pdf`, content: Buffer.from(pdf) }],
      })
      if (result.ok) sent++
      else failed.push({ employeeCode: payslip.employee.employeeCode, reason: result.error || "Delivery failed" })
    } catch (error) {
      failed.push({ employeeCode: payslip.employee.employeeCode, reason: (error as Error).message })
    }
  }

  await auditTenant(tid, ctx.user, "payroll.payslips_emailed", {
    entityType: "PayrollRun",
    entityId: run.id,
    meta: { period: run.period, sent, failed: failed.length, skipped: skipped.length },
  })
  return ok({
    ok: true,
    sent,
    failed,
    skipped,
    message: `${sent} payslip email(s) sent${failed.length ? `, ${failed.length} failed` : ""}${skipped.length ? `, ${skipped.length} employees have no email on file` : ""}.`,
  })
})
