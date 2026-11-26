import { readJsonArray } from "@/lib/server/json"
import { isCatalogPlan } from "@/lib/plans"
import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"
import { ALL_MODULE_KEYS, parsePlanModules } from "@/lib/plans"

const planSchema = z.object({
  code: z.string().min(2).max(20),
  name: z.string().min(2).max(40),
  description: z.string().max(300),
  priceMonthly: z.number().int().min(0),
  priceAnnual: z.number().int().min(0),
  maxEmployees: z.number().int().min(0),
  trialDays: z.number().int().min(0),
  features: z.array(z.string()).min(1),
  modules: z
    .array(z.string())
    .refine((keys) => keys.every((k) => ALL_MODULE_KEYS.includes(k)), "Unknown module key")
    .default([]),
  sortOrder: z.number().int().default(0),
})

export const GET = route(async (req) => {
  await requirePlatform(req)
  const plans = await db.plan.findMany({ orderBy: { sortOrder: "asc" } })
  const subs = await db.subscription.groupBy({ by: ["planId"], _count: { _all: true } })
  const subMap = new Map(subs.map((s) => [s.planId, s._count._all]))
  return ok({
    plans: plans.map((p) => ({ ...p, features: readJsonArray<string>(p.features), modules: parsePlanModules(p.modules), catalogManaged: isCatalogPlan(p.code), subscribers: subMap.get(p.id) || 0 })),
  })
})

export const POST = route(async (req) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN"])
  const body = await parseBody(req, planSchema)
  const exists = await db.plan.findUnique({ where: { code: body.code } })
  if (exists) throw new ApiError(409, "Plan code already exists")
  const plan = await db.plan.create({ data: { ...body, modules: JSON.stringify(parsePlanModules(body.modules)), features: JSON.stringify(body.features) } })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "plan.created", { entityType: "Plan", entityId: plan.id, meta: { code: plan.code } })
  return ok({ ok: true, plan: { ...plan, features: body.features, modules: parsePlanModules(plan.modules) } }, 201)
})
