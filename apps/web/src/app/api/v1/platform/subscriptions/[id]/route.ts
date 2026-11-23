import { z } from "zod"
import { platformDb as db } from "@/lib/db"
import { ok, ApiError, requirePlatform, route, parseBody, auditPlatform } from "@/lib/server/api"

const patchSchema = z.object({
  action: z.enum(["cancel", "renew", "extend-trial", "mark-past-due", "reactivate"]),
  days: z.number().int().min(1).max(90).optional(),
})

export const PATCH = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const admin = await requirePlatform(req, ["SUPER_ADMIN", "FINANCE"])
  const { id } = await params
  const body = await parseBody(req, patchSchema)
  const sub = await db.subscription.findUnique({ where: { id }, include: { tenant: true, plan: true } })
  if (!sub) throw new ApiError(404, "Subscription not found")

  if (body.action === "cancel") {
    await db.subscription.update({ where: { id }, data: { status: "CANCELLED", cancelledAt: new Date(), renewsAt: null } })
    await auditPlatform({ email: admin.user.email, role: admin.user.role }, "subscription.cancelled", { entityType: "Subscription", entityId: id, tenantSlug: sub.tenant.slug })
    return ok({ ok: true, message: `Subscription cancelled for ${sub.tenant.name}.` })
  }
  if (body.action === "renew" || body.action === "reactivate") {
    const renewsAt = new Date()
    renewsAt.setMonth(renewsAt.getMonth() + (sub.billingCycle === "ANNUAL" ? 12 : 1))
    await db.subscription.update({ where: { id }, data: { status: "ACTIVE", renewsAt, cancelledAt: null, trialEndsAt: null } })
    await db.tenant.update({ where: { id: sub.tenantId }, data: { status: "ACTIVE" } })
    await auditPlatform({ email: admin.user.email, role: admin.user.role }, body.action === "renew" ? "subscription.renewed" : "subscription.reactivated", { entityType: "Subscription", entityId: id, tenantSlug: sub.tenant.slug })
    return ok({ ok: true, message: `Subscription renewed until ${renewsAt.toDateString()}.` })
  }
  if (body.action === "extend-trial") {
    const days = body.days ?? 14
    const ends = sub.trialEndsAt && sub.trialEndsAt > new Date() ? new Date(sub.trialEndsAt.getTime() + days * 86400000) : new Date(Date.now() + days * 86400000)
    await db.subscription.update({ where: { id }, data: { status: "TRIALING", trialEndsAt: ends, cancelledAt: null } })
    await auditPlatform({ email: admin.user.email, role: admin.user.role }, "subscription.trial_extended", { entityType: "Subscription", entityId: id, tenantSlug: sub.tenant.slug, meta: { days } })
    return ok({ ok: true, message: `Trial extended until ${ends.toDateString()}.` })
  }
  // mark-past-due
  await db.subscription.update({ where: { id }, data: { status: "PAST_DUE" } })
  await auditPlatform({ email: admin.user.email, role: admin.user.role }, "subscription.past_due", { entityType: "Subscription", entityId: id, tenantSlug: sub.tenant.slug })
  return ok({ ok: true, message: `Subscription marked past due for ${sub.tenant.name}.` })
})
