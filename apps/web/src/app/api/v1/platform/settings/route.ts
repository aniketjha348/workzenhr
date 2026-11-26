import { readJson } from "@/lib/server/json"
import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"
import { PLATFORM_ADMIN_ROLES } from "@/lib/platform-roles"

export const GET = route(async (req) => {
  // Global kill switches and feature flags: super-admin only (writes already were).
  await requirePlatform(req, PLATFORM_ADMIN_ROLES)
  const row = await db.globalSetting.findUnique({ where: { id: "global" } })
  return ok({ settings: readJson<Record<string, unknown>>(row?.data, {}), updatedAt: row?.updatedAt ?? null })
})

const schema = z.object({
  brandName: z.string().min(1).max(40),
  supportEmail: z.string().email(),
  rootDomain: z.string().min(3).max(60),
  email: z.object({
    provider: z.string().max(30),
    fromAddress: z.string().email(),
    configured: z.boolean(),
  }),
  notifications: z.object({
    leaveRequests: z.boolean(),
    payrollEvents: z.boolean(),
    announcements: z.boolean(),
  }),
  featureFlags: z.object({
    ess: z.boolean(),
    recruitment: z.boolean(),
    performance: z.boolean(),
    documents: z.boolean(),
    payrollIndia: z.boolean(),
  }),
  maintenanceMode: z.boolean(),
})

export const PUT = route(async (req) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const body = await parseBody(req, schema)
  const data = JSON.stringify(body)
  await db.globalSetting.upsert({ where: { id: "global" }, create: { id: "global", data }, update: { data } })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "platform.settings_updated", { meta: body as unknown as Record<string, unknown> })
  return ok({ ok: true, settings: body })
})
