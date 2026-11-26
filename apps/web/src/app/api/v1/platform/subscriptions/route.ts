import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform, pageParams, enumParam } from "@/lib/server/api"
import { PLATFORM_FINANCE_ROLES } from "@/lib/platform-roles"

export const GET = route(async (req) => {
  await requirePlatform(req, PLATFORM_FINANCE_ROLES)
  const url = new URL(req.url)
  const { page, pageSize, skip, take } = pageParams(url)
  const status = enumParam(url.searchParams.get("status"), ["TRIALING", "ACTIVE", "PAST_DUE", "CANCELLED"] as const, "status")
  const where = { ...(status ? { status } : {}) }
  const [total, subs] = await Promise.all([
    db.subscription.count({ where }),
    db.subscription.findMany({
      where, orderBy: { updatedAt: "desc" }, skip, take,
      include: { plan: true, tenant: { select: { id: true, slug: true, name: true, ownerEmail: true } } },
    }),
  ])
  return ok({ total, page, pageSize, subscriptions: subs })
})

// assign / change plan for a tenant
const assignSchema = z.object({
  tenantId: z.string().min(1),
  planId: z.string().min(1),
  billingCycle: z.enum(["MONTHLY", "ANNUAL"]).default("MONTHLY"),
  trial: z.boolean().default(false),
})

export const POST = route(async (req) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN", "FINANCE"])
  const body = await parseBody(req, assignSchema)
  const tenant = await db.tenant.findUnique({ where: { id: body.tenantId }, include: { subscription: true } })
  if (!tenant) throw new ApiError(404, "Tenant not found")
  const plan = await db.plan.findUnique({ where: { id: body.planId } })
  if (!plan || !plan.isActive) throw new ApiError(422, "Plan is not available")
  if (plan.maxEmployees > 0) {
    // Seat limits apply to billable (currently employed) people, never to
    // soft-deleted or exited records.
    const count = await db.employee.count({
      where: {
        tenantId: tenant.id,
        deletedAt: null,
        employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] },
      },
    })
    if (count > plan.maxEmployees) {
      throw new ApiError(409, `Plan "${plan.name}" allows up to ${plan.maxEmployees} employees; tenant has ${count}.`)
    }
  }

  const trial = body.trial && plan.trialDays > 0
  const sub = tenant.subscription
    ? await db.subscription.update({
        where: { id: tenant.subscription.id },
        data: {
          planId: plan.id, billingCycle: body.billingCycle,
          status: trial ? "TRIALING" : "ACTIVE",
          trialEndsAt: trial ? new Date(Date.now() + plan.trialDays * 86400000) : null,
          cancelledAt: null,
        },
      })
    : await db.subscription.create({
        data: { tenantId: tenant.id, planId: plan.id, billingCycle: body.billingCycle, status: trial ? "TRIALING" : "ACTIVE" },
      })
  await db.tenant.update({ where: { id: tenant.id }, data: { status: tenant.status === "TRIALING" && !trial ? "ACTIVE" : tenant.status } })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "subscription.assigned", { entityType: "Subscription", entityId: sub.id, tenantSlug: tenant.slug, meta: { planCode: plan.code, cycle: body.billingCycle, trial } })
  return ok({ ok: true, subscription: sub, message: `${plan.name} (${body.billingCycle}) assigned to ${tenant.name}.` })
})
