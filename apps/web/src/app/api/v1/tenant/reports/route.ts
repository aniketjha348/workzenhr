import { ok, requireTenant, route } from "@/lib/server/api"
import { computeReport } from "@/lib/server/reports"

// Reports & analytics — computed from real tenant data, never hardcoded.
// Computation lives in lib/server/reports.ts, shared with the CSV export
// endpoint so the JSON API and the exports can never drift apart.
export const GET = route(async (req) => {
  const ctx = await requireTenant(req, "reports:read")
  const tid = ctx.tenant.id
  const type = new URL(req.url).searchParams.get("type") || "headcount"
  return ok(await computeReport(ctx, tid, type))
})
