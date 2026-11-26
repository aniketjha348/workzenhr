import { db } from "@/lib/db"
import {
  isLeadPiiRedacted,
  leadRetentionCutoff,
  leadRetentionDays,
  redactLeadActor,
  redactLeadMeta,
} from "@/lib/lead-retention"

const LEAD_ACTION = "lead.demo_requested"

export type LeadRetentionResult = {
  retentionDays: number
  cutoff: string
  scanned: number
  purged: number
  remaining: boolean
}

/**
 * Anonymise demo leads older than the retention window.
 *
 * Rows are updated in place (batched) so a large backlog never holds a long
 * transaction. Already-purged rows are skipped, which makes the sweep
 * idempotent and safe to run from the maintenance cron as often as needed.
 */
export async function purgeExpiredLeadPii(now: Date = new Date(), batchSize = 250): Promise<LeadRetentionResult> {
  const retentionDays = leadRetentionDays()
  const cutoff = leadRetentionCutoff(retentionDays, now)

  // Exclude rows already purged in the query, otherwise a large backlog of
  // purged rows would keep filling the batch and starve newer leads.
  const candidates = await db.platformAuditLog.findMany({
    where: {
      action: LEAD_ACTION,
      createdAt: { lt: cutoff },
      NOT: { meta: { contains: '"piiPurged":true' } },
    },
    orderBy: { createdAt: "asc" },
    take: batchSize + 1,
    select: { id: true, actorEmail: true, meta: true },
  })

  const pending = candidates.filter((row) => !isLeadPiiRedacted(row.meta))
  const batch = pending.slice(0, batchSize)

  let purged = 0
  for (const row of batch) {
    await db.platformAuditLog.update({
      where: { id: row.id },
      data: { actorEmail: redactLeadActor(row.actorEmail), meta: redactLeadMeta(row.meta) },
    })
    purged += 1
  }

  return {
    retentionDays,
    cutoff: cutoff.toISOString(),
    scanned: candidates.length,
    purged,
    // The next sweep still has work — run the cron again to drain the backlog.
    remaining: pending.length > batch.length,
  }
}
