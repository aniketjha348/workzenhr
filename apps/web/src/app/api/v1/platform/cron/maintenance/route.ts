import { NextResponse } from "next/server"
import { sweepSubscriptions } from "@/lib/server/subscription-lifecycle"

/**
 * Maintenance sweep for an external scheduler (ECS scheduled task / cron):
 *   curl -X POST -H "x-cron-secret: $CRON_SECRET" https://workzenhr.in/api/v1/platform/cron/maintenance
 *
 * Transitions: trial/renewal due → PAST_DUE, past-due grace exhausted →
 * tenant SUSPENDED + sessions revoked, scheduled cancellations → CANCELLED.
 * Idempotent; safe to run as often as every minute.
 */
async function handle(req: Request) {
  const secret = process.env.CRON_SECRET || ""
  if (!secret) {
    return NextResponse.json({ error: "CRON_SECRET is not configured" }, { status: 503 })
  }
  const supplied = req.headers.get("x-cron-secret") || ""
  if (supplied !== secret) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 })
  }
  const startedAt = Date.now()
  const result = await sweepSubscriptions()
  return NextResponse.json({ ok: true, ...result, durationMs: Date.now() - startedAt })
}

export const GET = handle
export const POST = handle
