// Shared types for the payroll modules.
export interface RuleRow { id: string; key: string; name: string; version: number; effectiveFrom: string; config: Record<string, unknown> }
export interface RunRow { id: string; period: string; status: string; employeeCount: number; totalGross: number; totalDeductions: number; totalNet: number; processedBy: string | null; approvedBy: string | null; processedAt: string | null; approvedAt: string | null; paidAt: string | null }

export interface PayslipData {
  payslip: {
    id: string; gross: number; totalEarnings: number; totalDeductions: number; netPay: number
    earnings: Array<{ name: string; amount: number }>; deductions: Array<{ name: string; amount: number }>
    taxBreakup: Record<string, Record<string, unknown>>
    employee: { firstName: string; lastName: string; employeeCode: string; email: string | null; designation: { title: string } | null; department: { name: string } | null }
    payrollRun: { period: string; status: string; paidAt: string | null }
  }
  org: { name: string; slug: string }
}
