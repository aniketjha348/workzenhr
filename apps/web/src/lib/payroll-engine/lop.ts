// ---------------------------------------------------------------------------
// One definition of "how many unpaid days does this attendance record mean".
//
// The rule was copy-pasted into four write paths and one of them (the single
// record correction) never wrote `lopDays` at all, so HR could change ABSENT to
// PRESENT and the employee still lost a day's pay. Payroll then re-derived a
// second, slightly different rule from the same row.
// ---------------------------------------------------------------------------

export interface LopSource {
  status: string
  /** Explicit value stored on the record (preferred when > 0). */
  lopDays?: number | null
  note?: string | null
}

/**
 * - an explicit lopDays value wins (it can be 0 for an approved paid half-day)
 * - ABSENT = 1 day
 * - HALF_DAY = 0.5 day, unless the record is an approved leave (paid)
 * - everything else = 0
 */
export function deriveLopDays(record: LopSource): number {
  const explicit = Number(record.lopDays) || 0
  if (explicit > 0) return explicit
  const approvedLeave = (record.note || "").startsWith("Approved leave:")
  if (record.status === "ABSENT") return 1
  if (record.status === "HALF_DAY") return approvedLeave ? 0 : 0.5
  return 0
}
