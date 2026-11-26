import { readJson, readJsonArray } from "@/lib/server/json"
import { platformDb as db } from "@/lib/db"
import { ok, requirePlatform, route } from "@/lib/server/api"
import { PLATFORM_FINANCE_ROLES } from "@/lib/platform-roles"

export const GET = route(async (req) => {
  // MRR, payments and revenue: finance-side staff only.
  await requirePlatform(req, PLATFORM_FINANCE_ROLES)

  const [tenants, subsWithPlan, employeesByTenant, recentLogs, payments, plans] = await Promise.all([
    db.tenant.findMany({ where: { deletedAt: null }, select: { id: true, slug: true, name: true, status: true, createdAt: true, ownerEmail: true } }),
    db.subscription.findMany({ include: { plan: true, tenant: true } }),
    // Billable seats only — exited/deleted employees must not inflate MRR.
    db.employee.groupBy({
      by: ["tenantId"],
      where: { deletedAt: null, employmentStatus: { in: ["ACTIVE", "PROBATION", "NOTICE_PERIOD"] } },
      _count: { _all: true },
    }),
    db.platformAuditLog.findMany({ orderBy: { createdAt: "desc" }, take: 12 }),
    // Revenue is reported net of GST (baseAmount); legacy rows fall back to amount.
    db.payment.findMany({ where: { status: "PAID" }, select: { amount: true, baseAmount: true, paidAt: true } }),
    db.plan.findMany({ orderBy: { sortOrder: "asc" } }),
  ])

  const empCount = new Map(employeesByTenant.map((r) => [r.tenantId, r._count._all]))
  const tenantById = new Map(tenants.map((t) => [t.id, t]))

  const active = tenants.filter((t) => t.status === "ACTIVE").length
  const trialing = tenants.filter((t) => t.status === "TRIALING").length
  const suspended = tenants.filter((t) => t.status === "SUSPENDED").length
  const pastDue = subsWithPlan.filter((s) => s.status === "PAST_DUE").length
  const totalEmployees = [...empCount.values()].reduce((a, b) => a + b, 0)

  // MRR = sum(priceMonthly × employeeCount) for ACTIVE subscriptions on live tenants
  let mrr = 0
  const planBreakdown: Record<string, number> = {}
  for (const s of subsWithPlan) {
    const t = tenantById.get(s.tenantId)
    if (!t) continue
    planBreakdown[s.plan.code] = (planBreakdown[s.plan.code] || 0) + 1
    if (t.status === "SUSPENDED" || t.status === "DELETED") continue
    if (s.status === "ACTIVE" && s.billingCycle === "MONTHLY") mrr += s.plan.priceMonthly * (empCount.get(t.id) || 0)
    if (s.status === "ACTIVE" && s.billingCycle === "ANNUAL") mrr += Math.round((s.plan.priceAnnual * (empCount.get(t.id) || 0)) / 12)
  }

  // tenant growth by month (last 12)
  const growth: { month: string; count: number }[] = []
  const now = new Date()
  for (let i = 11; i >= 0; i--) {
    const dt = new Date(now.getFullYear(), now.getMonth() - i, 1)
    const key = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}`
    const count = tenants.filter((t) => {
      const c = new Date(t.createdAt)
      return `${c.getFullYear()}-${String(c.getMonth() + 1).padStart(2, "0")}` === key
    }).length
    growth.push({ month: dt.toLocaleString("en", { month: "short" }), count })
  }

  // revenue by month (last 6)
  const revenue: { month: string; amount: number }[] = []
  for (let i = 5; i >= 0; i--) {
    const dt = new Date(now.getFullYear(), now.getMonth() - i, 1)
    const key = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}`
    const amount = payments.filter((p) => {
      if (!p.paidAt) return false
      const c = new Date(p.paidAt)
      return `${c.getFullYear()}-${String(c.getMonth() + 1).padStart(2, "0")}` === key
    }).reduce((a, p) => a + (p.baseAmount || p.amount), 0)
    revenue.push({ month: dt.toLocaleString("en", { month: "short" }), amount })
  }

  const newThisMonth = tenants.filter((t) => {
    const c = new Date(t.createdAt)
    return c.getMonth() === now.getMonth() && c.getFullYear() === now.getFullYear()
  }).length

  const tenantBySlug = new Map(tenants.map((t) => [t.slug, t]))
  const enrichedLogs = recentLogs.map((l) => ({
    ...l,
    meta: readJson<Record<string, unknown> | null>(l.meta, null),
    tenantName: l.tenantSlug ? tenantBySlug.get(l.tenantSlug)?.name ?? l.tenantSlug : null,
  }))

  return ok({
    stats: {
      totalTenants: tenants.length, active, trialing, suspended, pastDue,
      totalEmployees, mrr, arr: mrr * 12, newThisMonth,
      activePaid: subsWithPlan.filter((s) => {
        const t = tenantById.get(s.tenantId)
        return s.status === "ACTIVE" && t && t.status !== "SUSPENDED" && t.status !== "DELETED"
      }).length,
      trialConversions: subsWithPlan.filter((s) => {
        const t = tenantById.get(s.tenantId)
        return s.status === "ACTIVE" && s.cancelledAt === null && t && t.status !== "SUSPENDED" && t.status !== "DELETED"
      }).length,
    },
    planBreakdown,
    plans: plans.map((p) => ({ ...p, features: readJsonArray<string>(p.features) })),
    growth, revenue, recentActivities: enrichedLogs,
  })
})
