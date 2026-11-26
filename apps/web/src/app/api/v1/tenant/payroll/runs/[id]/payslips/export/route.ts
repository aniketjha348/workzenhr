import { db } from "@/lib/db"
import { ApiError, requireTenant, route, auditTenant } from "@/lib/server/api"
import { assertPayrollStaff } from "@/lib/server/payslip"
import { buildPayslipPdf, payslipToPdfData } from "@/lib/server/payslip-pdf"
import { createZip, type ZipEntry } from "@/lib/server/zip"

// Bulk payslip PDFs for one payroll run, delivered as a ZIP. Payroll-staff
// only — employees always use their own single-payslip download.
export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id

  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  if (run.status === "CANCELLED") throw new ApiError(409, "This payroll run was cancelled", "RUN_CANCELLED")

  const payslips = await db.payslip.findMany({
    where: { payrollRunId: id, tenantId: tid },
    include: {
      employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, email: true, pan: true, uan: true, bankAccountNumber: true, bankIfsc: true, bankName: true, department: { select: { name: true } }, designation: { select: { title: true } }, joiningDate: true } },
      payrollRun: { select: { period: true, status: true } },
    },
    orderBy: { employee: { employeeCode: "asc" } },
  })
  if (payslips.length === 0) throw new ApiError(404, "No payslips in this run yet", "NO_PAYSLIPS")

  const files: ZipEntry[] = []
  for (const payslip of payslips) {
    const pdf = await buildPayslipPdf(payslipToPdfData(payslip, ctx.tenant.name))
    files.push({ name: `payslip-${payslip.employee.employeeCode}-${run.period}.pdf`, data: pdf })
  }
  const zip = createZip(files)
  await auditTenant(tid, ctx.user, "payroll.payslips_exported", { entityType: "PayrollRun", entityId: run.id, meta: { period: run.period, payslips: payslips.length } })

  return new Response(zip as unknown as BodyInit, {
    headers: {
      "Content-Type": "application/zip",
      "Cache-Control": "no-store",
      "Content-Disposition": `attachment; filename="payslips-${run.period}.zip"`,
    },
  })
})
