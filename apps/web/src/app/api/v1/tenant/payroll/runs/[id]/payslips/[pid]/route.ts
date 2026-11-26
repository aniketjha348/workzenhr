import { PAYROLL_STAFF_ROLES } from "@/lib/roles"
import { readJsonArray, readJson } from "@/lib/server/json"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route } from "@/lib/server/api"

// Payslip detail. Employees may view ONLY their own payslips (ESS);
// payroll roles may view any payslip in their tenant. Never both.
export const GET = route(async (req, { params }: { params: Promise<{ id: string; pid: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  const { id, pid } = await params
  const tid = ctx.tenant.id
  const payslip = await db.payslip.findFirst({
    where: { id: pid, payrollRunId: id, tenantId: tid },
    include: {
      employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, email: true, designation: { select: { title: true } }, department: { select: { name: true } } } },
      payrollRun: { select: { id: true, period: true, status: true, paidAt: true, approvedAt: true } },
    },
  })
  if (!payslip) throw new ApiError(404, "Payslip not found")

  if (ctx.user.role === "EMPLOYEE") {
    if (!ctx.user.employeeId || payslip.employee.id !== ctx.user.employeeId || payslip.payrollRun.status !== "PAID") {
      throw new ApiError(403, "You can only view your own payslips", "NO_PERMISSION")
    }
  } else if (!PAYROLL_STAFF_ROLES.has(ctx.user.role)) {
    // managers/recruiters etc. have no payroll visibility at all
    throw new ApiError(403, "You do not have permission to view payslips", "NO_PERMISSION")
  }

  return ok({
    payslip: {
      ...payslip,
      earnings: readJsonArray<Record<string, unknown>>(payslip.earnings),
      deductions: readJsonArray<Record<string, unknown>>(payslip.deductions),
      taxBreakup: readJson<Record<string, unknown>>(payslip.taxBreakup, {}),
    },
    org: { name: ctx.tenant.name, slug: ctx.tenant.slug },
  })
})
