import { requireTenant, route } from "@/lib/server/api"
import { loadPayslipForViewer } from "@/lib/server/payslip"
import { buildPayslipPdf, payslipToPdfData } from "@/lib/server/payslip-pdf"

// True PDF payslip download. Same access rules as the HTML payslip — they live
// in lib/server/payslip.ts and cannot drift apart.
export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:self:read")
  const { id } = await params
  // tenantId scoping and viewer permission checks live in loadPayslipForViewer
  const payslip = await loadPayslipForViewer(ctx, ctx.tenant.id, id)
  const pdf = await buildPayslipPdf(payslipToPdfData(payslip, ctx.tenant.name))
  return new Response(pdf as unknown as BodyInit, {
    headers: {
      "Content-Type": "application/pdf",
      "Cache-Control": "no-store",
      "Content-Disposition": `attachment; filename="payslip-${payslip.employee.employeeCode}-${payslip.payrollRun.period}.pdf"`,
    },
  })
})
