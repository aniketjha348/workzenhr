// Idempotent, NON-destructive sync of global settings + subscription plans.
// Runs on every container boot so pricing/module bundles in the database always
// match src/lib/plans.ts (the single source of truth). Unlike the full seed it
// never touches tenant data. Run: bun prisma/sync-plans.ts
import { db } from "./seed/helpers"
import { seedGlobalAndPlans } from "./seed/plans"

async function main() {
  await seedGlobalAndPlans()
  console.log("Global settings + plans synced from src/lib/plans.ts")
}

main()
  .catch((e) => { console.error(e); process.exit(1) })
  .finally(() => db.$disconnect())
