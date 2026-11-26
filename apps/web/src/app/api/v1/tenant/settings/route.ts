import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { ok, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { readJson } from "@/lib/server/json"

export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const row = await db.tenantSetting.findUnique({ where: { tenantId: ctx.tenant.id } })
  const tenant = await platformDb.tenant.findUnique({ where: { id: ctx.tenant.id } })
  return ok({
    tenant: tenant ? { id: tenant.id, name: tenant.name, slug: tenant.slug, ownerEmail: tenant.ownerEmail, branding: readJson<Record<string, unknown>>(tenant.branding, {}), status: tenant.status } : null,
    settings: readJson<Record<string, unknown>>(row?.data, {}),
  })
})

const schema = z.object({
  orgName: z.string().min(2).max(80).optional(),
  workHoursPerDay: z.number().int().min(1).max(16).optional(),
  weekStart: z.enum(["MONDAY", "SUNDAY"]).optional(),
  workDays: z.array(z.enum(["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"])).optional(),
  fiscalYearStart: z.enum(["JANUARY", "APRIL"]).optional(),
  address: z.string().max(200).optional(),
  employeeCodePrefix: z.string().max(8).optional(),
  logoText: z.string().max(40).optional(),
  // Billing identity (used on GST invoices)
  gstin: z.string().regex(/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z][Z][0-9A-Z]$/, "Enter a valid 15-character GSTIN").optional().nullable(),
  gstState: z.string().regex(/^[A-Za-z]{2}$/, "Use the 2-letter state code (e.g. KA)").optional().nullable(),
  // Attendance policy
  geofence: z.union([
    z.object({
      name: z.string().max(60).optional(),
      latitude: z.number().min(-90).max(90),
      longitude: z.number().min(-180).max(180),
      radiusMeters: z.number().int().min(25).max(20000),
    }),
    z.array(z.object({
      name: z.string().max(60).optional(),
      latitude: z.number().min(-90).max(90),
      longitude: z.number().min(-180).max(180),
      radiusMeters: z.number().int().min(25).max(20000),
    })).max(20),
  ])
  .optional()
  .nullable(),
  allowHolidayPunch: z.boolean().optional(),
  requireSelfiePunch: z.boolean().optional(),
  // Fixed payslip allowances. Previously hardcoded in the payroll engine, which
  // meant a tenant could not change them however the structure was configured.
  payslipAllowances: z
    .object({
      conveyance: z.number().int().min(0).max(100000),
      medical: z.number().int().min(0).max(100000),
    })
    .optional(),
})

export const PATCH = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const body = await parseBody(req, schema)
  const row = await db.tenantSetting.findUnique({ where: { tenantId: ctx.tenant.id } })
  const current = readJson<Record<string, unknown>>(row?.data, {})

  const { orgName, logoText, ...settingsPatch } = body
  if (orgName || logoText) {
    const tenant = await platformDb.tenant.findUnique({ where: { id: ctx.tenant.id } })
    const branding = readJson<Record<string, unknown>>(tenant?.branding, {})
    await platformDb.tenant.update({
      where: { id: ctx.tenant.id },
      data: {
        ...(orgName ? { name: orgName } : {}),
        ...(logoText ? { branding: JSON.stringify({ ...branding, logoText }) } : {}),
      },
    })
  }
  const merged = {
    ...current,
    ...settingsPatch,
    ...(settingsPatch.gstState ? { gstState: settingsPatch.gstState.toUpperCase() } : {}),
  }
  await db.tenantSetting.upsert({ where: { tenantId: ctx.tenant.id }, create: { tenantId: ctx.tenant.id, data: JSON.stringify(merged) }, update: { data: JSON.stringify(merged) } })
  await auditTenant(ctx.tenant.id, ctx.user, "settings.updated", { meta: body as Record<string, unknown> })
  return ok({ ok: true, settings: merged, message: "Organization settings saved." })
})
