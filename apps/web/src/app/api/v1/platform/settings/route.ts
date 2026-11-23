import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"

export const GET = route(async (req) => {
  await requirePlatform(req)
  const row = await db.globalSetting.findUnique({ where: { id: "global" } })
  return ok({ settings: row ? JSON.parse(row.data) : {}, updatedAt: row?.updatedAt ?? null })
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
