import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"

const schema = z.object({
  name: z.string().min(1).max(80),
  grade: z.string().max(50).optional(),
  role: z.string().max(80).optional(),
  grossMonthly: z.number().int().min(1),
  formula: z.record(z.string(), z.unknown()).default({}),
  isActive: z.boolean().default(true),
})

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const templates = await db.salaryTemplate.findMany({
    where: { tenantId: ctx.tenant.id },
    orderBy: { name: "asc" },
  })
  return ok({ templates })
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const body = await parseBody(req, schema)
  const template = await db.salaryTemplate.create({
    data: {
      tenantId: ctx.tenant.id,
      name: body.name,
      grade: body.grade ?? null,
      role: body.role ?? null,
      grossMonthly: body.grossMonthly,
      formula: JSON.stringify(body.formula),
      isActive: body.isActive,
    },
  })
  await auditTenant(ctx.tenant.id, ctx.user, "payroll.template.created", {
    entityType: "SalaryTemplate",
    entityId: template.id,
    meta: { name: template.name, grade: template.grade, role: template.role },
  })
  return ok({ template }, 201)
})
