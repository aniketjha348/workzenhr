// ---------------------------------------------------------------------------
// Seed: platform owner, plans, and demo tenants with rich data.
// Run: bun prisma/seed.ts
// ---------------------------------------------------------------------------
import { mkdirSync } from "fs"
import { join } from "path"
import { db } from "./seed/helpers"
import { seedGlobalAndPlans } from "./seed/plans"
import { cleanPreviousData, audit } from "./seed/tenants"
import { seedAcme } from "./seed/acme"
import { seedOtherTenants } from "./seed/other-tenants"

async function main() {
  if (process.env.NODE_ENV === "production" && process.env.ALLOW_SEED !== "true") {
    throw new Error("Refusing to run destructive seed in production without ALLOW_SEED=true")
  }
  console.log("Seeding WorkZenHR platform…")
  const storageRoot = join(process.cwd(), "db", "storage")
  mkdirSync(storageRoot, { recursive: true })
  const plans = await seedGlobalAndPlans()
  await cleanPreviousData()
  await seedAcme(plans, storageRoot, audit)
  await seedOtherTenants(plans, audit)

  console.log("Seed complete.")
  console.log("Platform admin:   admin@workzenhr.in / SuperAdmin@123")
  console.log("Tenant (Acme):    owner@acme.com | hr@acme.com | payroll@acme.com | recruiter@acme.com | employee@acme.com | manager@acme.com — password: Acme@123")
  console.log("Tenant (Technova): owner@technova.com — password: Technova@123")
}

main()
  .catch((e) => { console.error(e); process.exit(1) })
  .finally(() => db.$disconnect())
