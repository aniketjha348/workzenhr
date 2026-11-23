import { z } from "zod"
import { db } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"

// Versioned statutory rules — configuration, never code.
//
// VERSIONING MODEL: every save creates a new VERSION with an EFFECTIVE FROM
// date. Older versions stay active as history — payroll runs resolve the
// rule set in force for their period (latest effectiveFrom ≤ period start,
// ties broken by higher version). A version is only "off" when explicitly
// disabled by platform/tenant admins.
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  const tid = ctx.tenant.id
  const rules = await db.payrollRule.findMany({
    where: { tenantId: tid, isActive: true },
    orderBy: [{ key: "asc" }, { effectiveFrom: "desc" }, { version: "desc" }],
  })
  return ok({ rules: rules.map((r) => ({ ...r, config: JSON.parse(r.config) })) })
})

const createSchema = z.object({
  key: z.enum(["EPF", "ESI", "PT", "TDS", "GRATUITY", "LWF", "OTHER"]),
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
  const rule = await db.payrollRule.create({
    data: { tenantId: tid, key: body.key, name: body.name, category: "STATUTORY", config: JSON.stringify(body.config), version, effectiveFrom: body.effectiveFrom, isActive: true },
  })
  await auditTenant(tid, ctx.user, "payroll_rule.versioned", { entityType: "PayrollRule", entityId: rule.id, meta: { key: body.key, version, effectiveFrom: body.effectiveFrom } })
  return ok({ ok: true, rule: { ...rule, config: body.config }, message: `${body.name} v${version} saved — in force from ${body.effectiveFrom}. Older versions remain as history; runs pick the set effective for their period.` }, 201)
})
