import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { isoDateSchema } from "@/lib/payroll-engine/validation"

const componentSchema = z.object({ name: z.string().min(1).max(50), type: z.enum(["EARNING", "DEDUCTION"]), amount: z.number().int().min(0) })

const createSchema = z.object({
  employeeId: z.string().min(1),
  effectiveFrom: isoDateSchema,
  grossMonthly: z.number().int().min(1),
  basicPercent: z.number().int().min(10).max(90).default(50),
  hraPercent: z.number().int().min(0).max(60).default(20),
  components: z.array(componentSchema).default([]),
  note: z.string().max(200).optional(),
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const tid = ctx.tenant.id
  const url = new URL(req.url)
  const employeeId = url.searchParams.get("employeeId")
  const structures = await db.salaryStructure.findMany({
    where: { tenantId: tid, isActive: true, ...(employeeId ? { employeeId } : {}) },
    include: { employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } } } },
    orderBy: { updatedAt: "desc" },
  })
  return ok({ structures: structures.map((s) => ({ ...s, components: JSON.parse(s.components) })) })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  const employee = await db.employee.findFirst({ where: { id: body.employeeId, tenantId: tid, deletedAt: null } })
  if (!employee) throw new ApiError(404, "Employee not found in this workspace")

  const customSum = body.components.reduce((s, c) => s + c.amount, 0)
  const basic = Math.round((body.grossMonthly * body.basicPercent) / 100)
  const hra = Math.round((body.grossMonthly * body.hraPercent) / 100)
  if (basic + hra + 2850 + customSum > body.grossMonthly) {
    throw new ApiError(422, "Basic + HRA + fixed allowances + components exceed the gross monthly amount")
  }

  const structure = await db.$transaction(async (tx) => {
    await tx.salaryStructure.updateMany({ where: { tenantId: tid, employeeId: body.employeeId, isActive: true }, data: { isActive: false } })
    return tx.salaryStructure.create({
      data: {
        tenantId: tid, employeeId: body.employeeId, effectiveFrom: body.effectiveFrom,
        grossMonthly: body.grossMonthly, basicPercent: body.basicPercent, hraPercent: body.hraPercent,
        components: JSON.stringify(body.components), note: body.note,
      },
    })
  })
  await auditTenant(tid, ctx.user, "salary_structure.created", { entityType: "SalaryStructure", entityId: structure.id, meta: { employee: employee.employeeCode, gross: body.grossMonthly } })
  return ok({ ok: true, structure: { ...structure, components: body.components }, message: `Salary structure saved for ${employee.firstName} ${employee.lastName}.` }, 201)
})
