// Demo-lead PII retention policy.
//
// Marketing demo requests are captured as `lead.demo_requested` platform audit
// events (there is no separate lead table). Audit rows themselves must survive
// for the sales/audit trail, but the personal data inside them (name, email,
// phone, company) must not be kept forever. After the retention window the row
// is anonymised in place: contact fields are dropped and the actor email is
// replaced with a stable, non-reversible hash so duplicate requests can still
// be correlated without exposing the person.
import { createHash } from "node:crypto"

/** Default retention window in days (overridable with LEAD_RETENTION_DAYS). */
export const DEFAULT_LEAD_RETENTION_DAYS = 180

export function leadRetentionDays(env: NodeJS.ProcessEnv = process.env): number {
  const raw = Number.parseInt(env.LEAD_RETENTION_DAYS || "", 10)
  if (Number.isFinite(raw) && raw > 0) return raw
  return DEFAULT_LEAD_RETENTION_DAYS
}

export function leadRetentionCutoff(days: number, now: Date = new Date()): Date {
  return new Date(now.getTime() - days * 86_400_000)
}

/** True when a lead's meta has already been through the retention sweep. */
export function isLeadPiiRedacted(meta: string | null): boolean {
  if (!meta) return false
  try {
    const parsed = JSON.parse(meta) as { piiPurged?: unknown }
    return parsed?.piiPurged === true
  } catch {
    return false
  }
}

/** Keep only non-identifying booking facts; drop name, email, phone, company. */
export function redactLeadMeta(meta: string | null): string {
  let requestedAt: string | null = null
  let teamSize: string | null = null
  try {
    const parsed = JSON.parse(meta || "{}") as { requestedAt?: unknown; teamSize?: unknown }
    requestedAt = typeof parsed.requestedAt === "string" ? parsed.requestedAt : null
    teamSize = typeof parsed.teamSize === "string" ? parsed.teamSize : null
  } catch {
    // Malformed meta is dropped entirely — never keep PII we cannot parse.
  }
  return JSON.stringify({ piiPurged: true, requestedAt, teamSize })
}

/** `redacted:<hash>` preserves correlation without storing the address. */
export function redactLeadActor(email: string): string {
  const digest = createHash("sha256").update(email.trim().toLowerCase()).digest("hex").slice(0, 12)
  return `redacted:${digest}`
}
