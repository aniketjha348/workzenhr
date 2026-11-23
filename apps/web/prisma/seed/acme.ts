// Acme Industries — rich demo tenant (tenant 1).
import { db, rand, pick, d, fmt, iso, monthKey, isWeekend, today } from "./helpers"
import { seedAcmeOrganization } from "./employees"
import { seedAcmePayroll } from "./payroll"
import { seedAcmeWorkforce } from "./acme-workforce"
import { seedAcmeExtras } from "./acme-extras"

export async function seedAcme(plans: Record<string, string>, storageRoot: string, audit: (actorEmail: string, actorRole: string, action: string, entityType?: string, entityId?: string, tenantSlug?: string) => Promise<unknown>) {
  // =====================================================================
  // TENANT 1 — Acme Industries (rich demo data)
  // =====================================================================
  const acme = await db.tenant.create({
    data: {
      slug: "acme", name: "Acme Industries Pvt. Ltd.", status: "ACTIVE",
      ownerName: "Aarav Mehta", ownerEmail: "owner@acme.com",
      branding: JSON.stringify({ logoText: "Acme Industries", accent: "emerald" }),
      provisionedAt: d(-185), createdAt: d(-185),
      settings: JSON.stringify({ setupComplete: true }),
    },
  })
  const acmeSub = await db.subscription.create({
    data: {
      tenantId: acme.id, planId: plans.PROFESSIONAL, status: "ACTIVE", billingCycle: "MONTHLY",
      startedAt: d(-183), renewsAt: d(20),
    },
  })
  for (let i = 6; i >= 1; i--) {
    // Ravi Teja joined Sep 2026 — invoices from Oct onward bill 16 seats
    const seats = i <= 2 ? 16 : 15
    const amount = 99 * seats
    await db.payment.create({
      data: {
        tenantId: acme.id, subscriptionId: acmeSub.id, invoiceNumber: `INV-2025-${String(100 + (7 - i)).padStart(4, "0")}`,
        amount, status: "PAID", provider: "RAZORPAY", reference: `pay_${Math.floor(rand() * 1e9).toString(36)}`,
        description: `WorkZenHR Professional — monthly subscription (${seats} seats)`, paidAt: d(-30 * i + 3), createdAt: d(-30 * i),
      },
    })
  }
  await audit("admin@workzenhr.in", "SUPER_ADMIN", "tenant.created", "Tenant", acme.slug, "acme")
  await audit("finance@workzenhr.in", "FINANCE", "subscription.assigned", "Subscription", acmeSub.id, "acme")
  const { depts, empDefs, emps, empList, lts, ltDefs, year } = await seedAcmeOrganization(acme.id)
  await seedAcmePayroll(acme.id, empDefs, empList, year)
  await seedAcmeWorkforce(acme.id, empDefs, emps, empList, lts, year)
  await seedAcmeExtras(acme.id, storageRoot, depts, emps, lts, year)
}
