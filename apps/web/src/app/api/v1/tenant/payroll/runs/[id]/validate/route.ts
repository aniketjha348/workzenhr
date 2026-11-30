import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, assertPayrollStaff } from "@/lib/server/api"
import { validatePayRunRows } from "@/lib/payroll-engine/validators"
import { readJsonArray } from "@/lib/server/json"

export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const { id } = await params
  const tid = ctx.tenant.id
  const run = await db.payrollRun.findFirst({ where: { id, tenantId: tid } })
  if (!run) throw new ApiError(404, "Payroll run not found")
  const payslips = await db.payslip.findMany({
    where: { tenantId: tid, payrollRunId: id },
    include: { employee: { select: { employeeCode: true, pan: true, uan: true, bankAccountNumber: true, bankIfsc: true } } },
  })
  const flags = validatePayRunRows(payslips.map((p) => ({
    employeeId: p.employeeId,
    employeeCode: p.employee.employeeCode,
    netPay: p.netPay,
    pan: p.employee.pan,
    uan: p.employee.uan,
    bankAccountNumber: p.employee.bankAccountNumber,
    bankIfsc: p.employee.bankIfsc,
  })))
  const items = await db.payRunItem.findMany({ where: { tenantId: tid, payrollRunId: id } })
  const storedFlags = items.flatMap((i) => readJsonArray<Record<string, unknown>>(i.flags))
  return ok({
    blocking: flags.some((f) => f.blocking) || storedFlags.some((f) => f.blocking === true),
    flags,
    storedFlags,
  })
})
