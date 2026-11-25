import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { isoDateSchema } from "@/lib/payroll-engine/validation"
import { localNow } from "@/lib/time-ist"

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
  const includeHistory = url.searchParams.get("history") === "1"
  const today = localNow(ctx.tenant.timezone).date
  // Current structures plus revisions scheduled for the future; fully
  // superseded history stays hidden unless ?history=1.
  const scope = includeHistory ? {} : { OR: [{ isActive: true }, { effectiveFrom: { gt: today } }] }
  const structures = await db.salaryStructure.findMany({
    where: { tenantId: tid, ...scope, ...(employeeId ? { employeeId } : {}) },
    include: { employee: { select: { id: true, firstName: true, lastName: true, employeeCode: true, department: { select: { name: true } } } } },
    orderBy: [{ employeeId: "asc" }, { effectiveFrom: "desc" }],
  })
  return ok({
    structures: structures.map((s) => ({
      ...s,
      components: JSON.parse(s.components),
      // Structures dated in the future are valid history; the run ignores them
      // until their effective date is reached.
      effective: s.effectiveFrom <= today,
    })),
  })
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

  // Salary revisions are effective-dated history, never destructive:
  // - a newer structure is stored alongside the old one and wins from its date
  // - a structure dated in the future stays inactive until its effective date
  // - only structures that start on/before the new one are superseded, so a
  //   retroactive entry does not silently overwrite a later revision
  const isFuture = body.effectiveFrom > localNow(ctx.tenant.timezone).date
  const structure = await db.$transaction(async (tx) => {
    // A future-dated revision must not deactivate the structure in force today.
    if (!isFuture) {
      await tx.salaryStructure.updateMany({
        where: {
          tenantId: tid,
          employeeId: body.employeeId,
          isActive: true,
          effectiveFrom: { lte: body.effectiveFrom },
        },
        data: { isActive: false },
      })
    }
    const sameDate = await tx.salaryStructure.findFirst({
      where: { tenantId: tid, employeeId: body.employeeId, effectiveFrom: body.effectiveFrom },
    })
    if (sameDate) {
      return tx.salaryStructure.update({
        where: { id: sameDate.id },
        data: {
          grossMonthly: body.grossMonthly, basicPercent: body.basicPercent, hraPercent: body.hraPercent,
          components: JSON.stringify(body.components), note: body.note, isActive: true,
        },
      })
    }
    return tx.salaryStructure.create({
      data: {
        tenantId: tid, employeeId: body.employeeId, effectiveFrom: body.effectiveFrom,
        grossMonthly: body.grossMonthly, basicPercent: body.basicPercent, hraPercent: body.hraPercent,
        components: JSON.stringify(body.components), note: body.note, isActive: !isFuture,
      },
    })
  })
  await auditTenant(tid, ctx.user, "salary_structure.created", { entityType: "SalaryStructure", entityId: structure.id, meta: { employee: employee.employeeCode, gross: body.grossMonthly } })
  return ok({ ok: true, structure: { ...structure, components: body.components }, message: `Salary structure saved for ${employee.firstName} ${employee.lastName}.` }, 201)
})
