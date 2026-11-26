import { readJsonArray } from "@/lib/server/json"
import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"
import { ALL_MODULE_KEYS, parsePlanModules } from "@/lib/plans"

const patchSchema = z.object({
  name: z.string().min(2).max(40).optional(),
  description: z.string().max(300).optional(),
  priceMonthly: z.number().int().min(0).optional(),
  priceAnnual: z.number().int().min(0).optional(),
  maxEmployees: z.number().int().min(0).optional(),
  trialDays: z.number().int().min(0).optional(),
  features: z.array(z.string()).optional(),
  modules: z
    .array(z.string())
    .refine((keys) => keys.every((k) => ALL_MODULE_KEYS.includes(k)), "Unknown module key")
    .optional(),
  isActive: z.boolean().optional(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const plan = await db.plan.findUnique({ where: { id } })
  if (!plan) throw new ApiError(404, "Plan not found")
  const { features, modules, ...rest } = body
  const updated = await db.plan.update({
    where: { id },
    data: {
      ...rest,
      ...(features ? { features: JSON.stringify(features) } : {}),
      ...(modules ? { modules: JSON.stringify(parsePlanModules(modules)) } : {}),
    },
  })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "plan.updated", { entityType: "Plan", entityId: id, meta: body as Record<string, unknown> })
  return ok({ ok: true, plan: { ...updated, features: readJsonArray<string>(updated.features), modules: parsePlanModules(updated.modules) } })
})

// soft-disable instead of hard delete (subscriptions may reference it)
export const DELETE = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const { id } = await params
  const inUse = await db.subscription.count({ where: { planId: id } })
  if (inUse > 0) {
    await db.plan.update({ where: { id }, data: { isActive: false } })
    await auditPlatform({ email: admin.user.email, role: admin.user.role }, "plan.deactivated", { entityType: "Plan", entityId: id })
    return ok({ ok: true, message: "Plan has active subscriptions — deactivated instead of deleted." })
  }
  await db.plan.delete({ where: { id } })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "plan.deleted", { entityType: "Plan", entityId: id })
  return ok({ ok: true, message: "Plan deleted." })
})
