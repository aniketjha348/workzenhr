import { readJsonArray, readJson } from "@/lib/server/json"
import { z } from "zod"
import { db, platformDb } from "@/lib/db"
import { ok, ApiError, requireTenant, route, parseBody, auditTenant } from "@/lib/server/api"
import { effectiveModulesForPlan, parsePlanModules, planByCode } from "@/lib/plans"
import { getGlobalSettings, disabledModuleKeys } from "@/lib/server/global-settings"
import { reconcileSubscription } from "@/lib/server/subscription-lifecycle"

function parseFeatures(s: string | null | undefined): string[] {
  return readJsonArray<string>(s, [])
}

function parseSettings(data: string | null | undefined): Record<string, unknown> {
  return readJson<Record<string, unknown>>(data, {})
}

/** Tenant billing surface: current subscription, seats, modules, invoices. */
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const tid = ctx.tenant.id

  // Apply any due lifecycle transition before reporting state.
  await reconcileSubscription(tid)

  const sub = await db.subscription.findFirst({ where: { tenantId: tid }, include: { plan: true } })
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = parseSettings(settingsRow?.data)
  const seats = Math.max(
    1,
    await db.employee.count({
      where: { tenantId: tid, deletedAt: null, employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] } },
    }),
  )
  const plans = await platformDb.plan.findMany({ where: { isActive: true }, orderBy: { sortOrder: "asc" } })
  const payments = await db.payment.findMany({ where: { tenantId: tid }, orderBy: { createdAt: "desc" }, take: 12 })

  const globalSettings = await getGlobalSettings()
  const disabled = disabledModuleKeys(globalSettings.featureFlags)
  return ok({
    subscription: sub
      ? {
          id: sub.id,
          status: sub.status,
          billingCycle: sub.billingCycle,
          renewsAt: sub.renewsAt,
          trialEndsAt: sub.trialEndsAt,
          cancelledAt: sub.cancelledAt,
          pastDueSince: sub.pastDueSince,
          paidSeats: sub.seats,
          plan: {
            id: sub.plan.id,
            code: sub.plan.code,
            name: sub.plan.name,
            description: sub.plan.description,
            priceMonthly: sub.plan.priceMonthly,
            priceAnnual: sub.plan.priceAnnual,
            maxEmployees: sub.plan.maxEmployees,
            features: parseFeatures(sub.plan.features),
          },
        }
      : null,
    seats,
    modules: effectiveModulesForPlan(sub?.plan.code ?? null, sub?.status, sub?.plan.modules).filter((m) => !disabled.has(m)),
    taxProfile: {
      gstin: typeof settings.gstin === "string" ? settings.gstin : null,
      gstState: typeof settings.gstState === "string" ? settings.gstState : null,
      pricesExcludeGst: true,
      gstRate: 18,
    },
    plans: plans.map((p) => ({
      id: p.id,
      code: p.code,
      name: p.name,
      description: p.description,
      priceMonthly: p.priceMonthly,
      priceAnnual: p.priceAnnual,
      maxEmployees: p.maxEmployees,
      features: parseFeatures(p.features),
      modules: planByCode(p.code)?.modules ?? parsePlanModules(p.modules),
    })),
    payments: payments.map((p) => ({
      id: p.id,
      invoiceNumber: p.invoiceNumber,
      amount: p.amount,
      baseAmount: p.baseAmount,
      cgst: p.cgst,
      sgst: p.sgst,
      igst: p.igst,
      currency: p.currency,
      status: p.status,
      description: p.description,
      paidAt: p.paidAt,
      createdAt: p.createdAt,
    })),
  })
})

const patchSchema = z.object({ action: z.enum(["cancel", "resume"]) })

/**
 * Self-serve cancellation (marketing says "cancel anytime"):
 * - paid subscription → stays active until the paid period ends, then CANCELLED
 * - trial / no renewal date → cancelled immediately
 * Resuming is only possible before the period actually ends.
 */
export const PATCH = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const tid = ctx.tenant.id
  const body = await parseBody(req, patchSchema)
  const sub = await db.subscription.findFirst({ where: { tenantId: tid } })
  if (!sub) throw new ApiError(409, "No subscription found for this workspace", "NO_SUBSCRIPTION")

  if (body.action === "cancel") {
    if (sub.status === "CANCELLED") throw new ApiError(409, "This subscription is already cancelled", "ALREADY_CANCELLED")
    const endsNow = sub.status === "TRIALING" || !sub.renewsAt
    await db.subscription.update({
      where: { id: sub.id },
      data: endsNow
        ? { status: "CANCELLED", cancelledAt: new Date() }
        : { cancelledAt: new Date() },
    })
    await auditTenant(tid, ctx.user, "subscription.cancelled", {
      entityType: "Subscription",
      entityId: sub.id,
      meta: { effective: endsNow ? "immediate" : sub.renewsAt },
    })
    return ok({
      ok: true,
      message: endsNow
        ? "Subscription cancelled. You keep access to core HR."
        : `Cancellation scheduled — paid features stay active until ${sub.renewsAt?.toDateString()}.`,
    })
  }

  if (sub.status === "CANCELLED" || (sub.renewsAt && sub.renewsAt <= new Date())) {
    throw new ApiError(409, "This subscription has ended. Choose a plan to start again.", "SUBSCRIPTION_ENDED")
  }
  await db.subscription.update({ where: { id: sub.id }, data: { cancelledAt: null } })
  await auditTenant(tid, ctx.user, "subscription.cancellation_reversed", { entityType: "Subscription", entityId: sub.id })
  return ok({ ok: true, message: "Cancellation withdrawn — your subscription will renew as before." })
})
