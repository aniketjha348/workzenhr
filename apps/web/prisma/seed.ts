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
  // The seed deletes every tenant. That is destructive in dev/staging too, so it
  // now requires an explicit opt-in everywhere (NODE_ENV is not a safety net).
  if (process.env.ALLOW_SEED !== "true") {
    throw new Error(
      "The seed deletes all tenant data. Re-run with ALLOW_SEED=true (or SEED_ALLOWED=1 in CI) to confirm.",
    )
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
