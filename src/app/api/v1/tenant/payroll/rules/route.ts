import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"

// Versioned statutory rules — configuration, never code
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const rules = await db.payrollRule.findMany({ where: { tenantId: ctx.tenant.id, isActive: true }, orderBy: [{ key: "asc" }, { version: "desc" }] })
  return ok({ rules: rules.map((r) => ({ ...r, config: JSON.parse(r.config) })) })
})

const createSchema = z.object({
  key: z.enum(["EPF", "ESI", "PT", "TDS", "OTHER"]),
  name: z.string().min(1).max(60),
  config: z.record(z.string(), z.unknown()),
  effectiveFrom: z.string().min(8),
})

export const POST = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, createSchema)
  const latest = await db.payrollRule.findFirst({ where: { tenantId: tid, key: body.key }, orderBy: { version: "desc" } })
  const version = (latest?.version || 0) + 1
  // deactivate older versions of the same key
  await db.payrollRule.updateMany({ where: { tenantId: tid, key: body.key }, data: { isActive: false } })
  const rule = await db.payrollRule.create({
    data: { tenantId: tid, key: body.key, name: body.name, category: "STATUTORY", config: JSON.stringify(body.config), version, effectiveFrom: body.effectiveFrom, isActive: true },
  })
  await auditTenant(tid, ctx.user, "payroll_rule.versioned", { entityType: "PayrollRule", entityId: rule.id, meta: { key: body.key, version } })
  return ok({ ok: true, rule: { ...rule, config: body.config }, message: `${body.name} v${version} saved. Applies from ${body.effectiveFrom}.` }, 201)
})
