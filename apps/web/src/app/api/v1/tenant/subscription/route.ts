import { db, platformDb } from "@/lib/db"
import { ok, requireTenant, route } from "@/lib/server/api"
import { effectiveModulesForPlan, planByCode } from "@/lib/plans"

function parseFeatures(s: string): string[] {
  try { const v = JSON.parse(s); return Array.isArray(v) ? v : [] } catch { return [] }
}

/**
 * Tenant billing surface: current subscription, seat count, effective modules,
 * purchasable plans and recent invoices. Everything is computed server-side.
 */
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "settings:manage")
  const tid = ctx.tenant.id

  const sub = await db.subscription.findFirst({ where: { tenantId: tid }, include: { plan: true } })
  const seats = Math.max(
    1,
    await db.employee.count({
      where: { tenantId: tid, deletedAt: null, employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] } },
    }),
  )
  const plans = await platformDb.plan.findMany({ where: { isActive: true }, orderBy: { sortOrder: "asc" } })
  const payments = await db.payment.findMany({ where: { tenantId: tid }, orderBy: { createdAt: "desc" }, take: 12 })

  return ok({
    subscription: sub
      ? {
          id: sub.id,
          status: sub.status,
          billingCycle: sub.billingCycle,
          renewsAt: sub.renewsAt,
          trialEndsAt: sub.trialEndsAt,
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
    modules: effectiveModulesForPlan(sub?.plan.code ?? null, sub?.status),
    plans: plans.map((p) => ({
      id: p.id,
      code: p.code,
      name: p.name,
      description: p.description,
      priceMonthly: p.priceMonthly,
      priceAnnual: p.priceAnnual,
      maxEmployees: p.maxEmployees,
      features: parseFeatures(p.features),
      modules: planByCode(p.code)?.modules ?? effectiveModulesForPlan(p.code, null),
    })),
    payments: payments.map((p) => ({
      id: p.id,
      invoiceNumber: p.invoiceNumber,
      amount: p.amount,
      currency: p.currency,
      status: p.status,
      description: p.description,
      paidAt: p.paidAt,
      createdAt: p.createdAt,
    })),
  })
})
