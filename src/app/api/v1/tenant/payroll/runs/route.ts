import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { computePayslip, type StatutoryConfigs } from "@/lib/payroll-engine"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const tid = ctx.tenant.id
  const runs = await db.payrollRun.findMany({ where: { tenantId: tid }, orderBy: { period: "desc" } })
  return ok({ runs })
})

const createSchema = z.object({ period: z.string().regex(/^\d{4}-\d{2}$/, "Period must be YYYY-MM"), note: z.string().max(200).optional() })

// Create a draft payroll run and immediately PROCESS (compute) it.
// Approving + marking paid are separate, permissioned steps.
export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)

  const existing = await db.payrollRun.findUnique({ where: { tenantId_period: { tenantId: tid, period: body.period } } })
  if (existing) throw new ApiError(409, `A payroll run for ${body.period} already exists (${existing.status.toLowerCase()})`)

  const [structures, rules] = await Promise.all([
    db.salaryStructure.findMany({ where: { tenantId: tid, isActive: true }, include: { employee: true } }),
    db.payrollRule.findMany({ where: { tenantId: tid, isActive: true } }),
  ])
  const ruleMap: StatutoryConfigs = {}
  for (const r of rules) ruleMap[r.key] = JSON.parse(r.config)

  const eligible = structures.filter((s) => s.employee && !s.employee.deletedAt)
  if (eligible.length === 0) throw new ApiError(409, "No active salary structures found — add salary structures first")

  const run = await db.payrollRun.create({
    data: { tenantId: tid, period: body.period, status: "DRAFT", processedBy: ctx.user.email, processedAt: new Date(), note: body.note },
  })

  let tg = 0, td = 0, tn = 0
  for (const s of eligible) {
    const calc = computePayslip(
      { grossMonthly: s.grossMonthly, basicPercent: s.basicPercent, hraPercent: s.hraPercent, components: JSON.parse(s.components) },
      ruleMap,
    )
    await db.payslip.create({
      data: {
        tenantId: tid, payrollRunId: run.id, employeeId: s.employeeId,
        gross: calc.gross, totalEarnings: calc.totalEarnings, totalDeductions: calc.totalDeductions, netPay: calc.netPay,
        earnings: JSON.stringify(calc.earnings), deductions: JSON.stringify(calc.deductions), taxBreakup: JSON.stringify(calc.taxBreakup),
      },
    })
    tg += calc.gross; td += calc.totalDeductions; tn += calc.netPay
  }
  const updated = await db.payrollRun.update({
    where: { id: run.id },
    data: { employeeCount: eligible.length, totalGross: tg, totalDeductions: td, totalNet: tn },
  })
  await auditTenant(tid, ctx.user, "payroll.processed", { entityType: "PayrollRun", entityId: run.id, meta: { period: body.period, employees: eligible.length, net: tn } })
  return ok({ ok: true, run: updated, message: `Processed ${eligible.length} payslips for ${body.period}.` }, 201)
})
