// Shared payslip loading + permission rules, used by the HTML payslip route,
// the PDF route and any future email/bulk delivery so the access rules for a
// payslip live in exactly one place.
import { db } from "@/lib/db"
import { ApiError } from "@/lib/server/api"
import type { TenantCtx } from "@/lib/server/auth"

export function parsePayslipLines(raw: string): Array<{ name: string; amount: number }> {
  try {
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed.filter((line) => line && typeof line.name === "string") : []
  } catch {
    return []
  }
}

import { PAYROLL_STAFF_ROLES as PAYROLL_STAFF_ROLE_SET } from "@/lib/roles"
const PAYROLL_STAFF_ROLES: ReadonlySet<string> = PAYROLL_STAFF_ROLE_SET

/** Bulk payslip operations (ZIP export, email) are payroll-staff only. */
export function assertPayrollStaff(ctx: { user: { role: string } }) {
  if (!PAYROLL_STAFF_ROLES.has(ctx.user.role)) {
    throw new ApiError(403, "Bulk payslip operations are restricted to payroll staff", "NO_PERMISSION")
  }
}

export async function loadPayslipForViewer(ctx: TenantCtx, tid: string, id: string) {
  const payslip = await db.payslip.findFirst({
    where: { id, tenantId: tid },
    include: {
      employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, email: true, pan: true, uan: true, bankAccountNumber: true, bankIfsc: true, bankName: true, department: { select: { name: true } }, designation: { select: { title: true } }, joiningDate: true } },
      payrollRun: { select: { period: true, status: true } },
    },
  })
  if (!payslip) throw new ApiError(404, "Payslip not found")

  const isPayrollStaff = PAYROLL_STAFF_ROLES.has(ctx.user.role)
  const isOwn = Boolean(ctx.user.employeeId) && ctx.user.employeeId === payslip.employeeId
  if (!isPayrollStaff && !isOwn) throw new ApiError(403, "You can only download your own payslip", "NO_PERMISSION")
  // Employees see a payslip only after payroll is marked paid.
  if (!isPayrollStaff && payslip.payrollRun.status !== "PAID") {
    throw new ApiError(409, "This payslip has not been published yet", "PAYSLIP_NOT_PUBLISHED")
  }
  return payslip
}

export type LoadedPayslip = NonNullable<Awaited<ReturnType<typeof loadPayslipForViewer>>>
