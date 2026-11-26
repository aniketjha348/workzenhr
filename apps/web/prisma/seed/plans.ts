// Global settings, subscription plans and platform users.
import { db, rand, pick, d, fmt, iso, monthKey, isWeekend, today } from "./helpers"
import { hashPassword } from "../../src/lib/server/passwords"
import { PLANS } from "../../src/lib/plans"
import { mkdirSync } from "fs"
import { join } from "path"

export async function seedGlobalAndPlans() {
  const storageRoot = join(process.cwd(), "db", "storage")
  mkdirSync(storageRoot, { recursive: true })
  // ---------------- Global setting ----------------
  await db.globalSetting.upsert({
    where: { id: "global" },
    create: {
      id: "global",
      data: JSON.stringify({
        brandName: "WorkZenHR",
        supportEmail: "support@workzenhr.in",
        rootDomain: "workzenhr.in",
        email: { provider: "SMTP", fromAddress: "no-reply@workzenhr.in", configured: true },
        notifications: { leaveRequests: true, payrollEvents: true, announcements: true },
        featureFlags: { ess: true, recruitment: true, performance: true, documents: true, payrollIndia: true },
        maintenanceMode: false,
      }),
    },
    update: {
      data: JSON.stringify({
        brandName: "WorkZenHR",
        supportEmail: "support@workzenhr.in",
        rootDomain: "workzenhr.in",
        email: { provider: "SMTP", fromAddress: "no-reply@workzenhr.in", configured: true },
        notifications: { leaveRequests: true, payrollEvents: true, announcements: true },
        featureFlags: { ess: true, recruitment: true, performance: true, documents: true, payrollIndia: true },
        maintenanceMode: false,
      }),
    },
  })
  // ---------------- Plans ----------------
  // Single source of truth: src/lib/plans.ts (module-priced bundles). The
  // landing page and runtime module gating import the same definitions.
  const planData = PLANS.map((p) => ({
    code: p.code,
    name: p.name,
    description: p.description,
    priceMonthly: p.priceMonthly,
    priceAnnual: p.priceAnnual,
    maxEmployees: p.maxEmployees,
    trialDays: p.trialDays,
    sortOrder: p.sortOrder,
    features: p.features,
    modules: p.modules,
  }))
  const plans: Record<string, string> = {}
  for (const p of planData) {
    const row = await db.plan.upsert({ where: { code: p.code }, create: { ...p, features: JSON.stringify(p.features), modules: JSON.stringify(p.modules) }, update: { ...p, features: JSON.stringify(p.features), modules: JSON.stringify(p.modules) } })
    plans[p.code] = row.id
  }
  // ---------------- Platform users ----------------
  // Create-only credentials: on re-runs (boot-time sync) never reset an
  // existing admin's password — that would undo deliberate rotations.
  await db.platformUser.upsert({
    where: { email: "admin@workzenhr.in" },
    create: { email: "admin@workzenhr.in", name: "Ishaan Verma", passwordHash: hashPassword("SuperAdmin@123"), role: "SUPER_ADMIN", status: "ACTIVE" },
    update: {},
  })
  await db.platformUser.upsert({
    where: { email: "support@workzenhr.in" },
    create: { email: "support@workzenhr.in", name: "Farah Khan", passwordHash: hashPassword("Support@123"), role: "SUPPORT", status: "ACTIVE" },
    update: {},
  })
  await db.platformUser.upsert({
    where: { email: "finance@workzenhr.in" },
    create: { email: "finance@workzenhr.in", name: "Nikhil Bose", passwordHash: hashPassword("Finance@123"), role: "FINANCE", status: "ACTIVE" },
    update: {},
  })

  // remove platform users left over from the previous brand domain (rebrand cleanup)
  await db.platformUser.deleteMany({ where: { email: { endsWith: "@meridianhr.io" } } })
  await db.platformUser.deleteMany({ where: { email: { endsWith: "@workzenhr.io" } } })
  return plans
}
