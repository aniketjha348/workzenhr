import { createHash, timingSafeEqual } from "node:crypto"
import { NextResponse } from "next/server"
import { sweepSubscriptions } from "@/lib/server/subscription-lifecycle"
import { purgeExpiredLeadPii } from "@/lib/server/lead-retention"

/**
 * Maintenance sweep for an external scheduler (ECS scheduled task / cron):
 *   curl -X POST -H "x-cron-secret: $CRON_SECRET" https://workzenhr.in/api/v1/platform/cron/maintenance
 *
 * Transitions: trial/renewal due → PAST_DUE, past-due grace exhausted →
 * tenant SUSPENDED + sessions revoked, scheduled cancellations → CANCELLED.
 * Also enforces the demo-lead PII retention window (see lead-retention.ts).
 * Idempotent; safe to run as often as every minute.
 */
async function handle(req: Request) {
  const secret = process.env.CRON_SECRET || ""
  if (!secret) {
    return NextResponse.json({ error: "CRON_SECRET is not configured" }, { status: 503 })
  }
  const supplied = req.headers.get("x-cron-secret") || ""
  // Constant-time comparison over fixed-length digests (length differences
  // must not leak through timing).
  const expectedDigest = createHash("sha256").update(secret).digest()
  const suppliedDigest = createHash("sha256").update(supplied).digest()
  if (!timingSafeEqual(expectedDigest, suppliedDigest)) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 })
  }
  const startedAt = Date.now()
  const [result, leads] = await Promise.all([sweepSubscriptions(), purgeExpiredLeadPii()])
  return NextResponse.json({ ok: true, ...result, leads, durationMs: Date.now() - startedAt })
}

// Mutations only — a GET must never trigger subscription/session side effects
// (prefetchers, link scanners and crawlers all issue GET requests).
export const POST = handle
