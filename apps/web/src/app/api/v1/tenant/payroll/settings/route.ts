import { z } from "zod"
import { ok, requireTenant, route, parseBody, auditTenant, assertPayrollStaff } from "@/lib/server/api"
import { getPayrollSettings, setPayrollSettings } from "@/lib/server/payroll-settings"

const schema = z.object({ prorationBasis: z.enum(["CALENDAR_DAYS", "FIXED_30"]) })

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:read")
  assertPayrollStaff(ctx)
  return ok({ settings: await getPayrollSettings(ctx.tenant.id) })
})

export const PUT = route(async (req) => {
  const ctx = await requireTenant(req, "payroll:manage")
  assertPayrollStaff(ctx)
  const body = await parseBody(req, schema)
  const settings = await setPayrollSettings(ctx.tenant.id, body)
  await auditTenant(ctx.tenant.id, ctx.user, "payroll.settings.updated", {
    entityType: "TenantSetting",
    meta: { prorationBasis: settings.prorationBasis },
  })
  return ok({ settings })
})
