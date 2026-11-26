// ---------------------------------------------------------------------------
// Leave year helpers — leave balances follow the tenant's fiscal year setting
// (April–March when configured, calendar year otherwise) and new joiners get a
// prorated entitlement for their first year.
// ---------------------------------------------------------------------------

export function leaveYearStart(settings: { fiscalYearStart?: string | null } | null | undefined): "JANUARY" | "APRIL" {
  return settings?.fiscalYearStart === "APRIL" ? "APRIL" : "JANUARY"
}

/** The leave-year label (start year) that a date belongs to. */
export function leaveYearFor(dateISO: string, fiscalYearStart?: string | null): number {
  const year = Number(dateISO.slice(0, 4))
  const month = Number(dateISO.slice(5, 7))
  if (!Number.isFinite(year) || !Number.isFinite(month)) return new Date().getFullYear()
  if (fiscalYearStart === "APRIL") return month >= 4 ? year : year - 1
  return year
}

export function leaveYearRange(year: number, fiscalYearStart?: string | null): { start: string; end: string } {
  if (fiscalYearStart === "APRIL") return { start: `${year}-04-01`, end: `${year + 1}-03-31` }
  return { start: `${year}-01-01`, end: `${year}-12-31` }
}

/**
 * Prorated annual entitlement for an employee joining inside the leave year.
 * Joining before the year starts → full entitlement; joining mid-year → the
 * remaining whole months (joining month counts) out of 12.
 */
export function proratedEntitlement(
  annualDays: number,
  joiningDate: string | null | undefined,
  year: number,
  fiscalYearStart?: string | null,
): number {
  if (annualDays <= 0) return 0
  if (!joiningDate) return annualDays
  const { start, end } = leaveYearRange(year, fiscalYearStart)
  if (joiningDate <= start) return annualDays
  if (joiningDate > end) return 0
  const startYear = Number(start.slice(0, 4))
  const startMonth = Number(start.slice(5, 7)) // 1-12
  const joinYear = Number(joiningDate.slice(0, 4))
  const joinMonth = Number(joiningDate.slice(5, 7))
  const elapsedMonths = (joinYear - startYear) * 12 + (joinMonth - startMonth)
  const remaining = Math.max(1, Math.min(12, 12 - elapsedMonths))
  return Math.max(0, Math.round((annualDays * remaining) / 12))
}

/** Days in the leave year already elapsed (used for accrual-style displays). */
export function monthsElapsedInLeaveYear(year: number, fiscalYearStart?: string | null, now = new Date()): number {
  const { start } = leaveYearRange(year, fiscalYearStart)
  const startYear = Number(start.slice(0, 4))
  const startMonth = Number(start.slice(5, 7))
  const months = (now.getUTCFullYear() - startYear) * 12 + (now.getUTCMonth() + 1 - startMonth) + 1
  return Math.max(0, Math.min(12, months))
}

export interface LeaveBalanceTotals {
  entitled: number
  used: number
  carriedOver: number
  adjustment: number
}

/** Days still available in the leave year: entitlement + carry-over + HR adjustments − used. */
export function leaveAvailable(balance: LeaveBalanceTotals): number {
  return (Number(balance.entitled) || 0) + (Number(balance.carriedOver) || 0) + (Number(balance.adjustment) || 0) - (Number(balance.used) || 0)
}

/**
 * Unused days from the previous leave year that carry into the new one,
 * clamped to the leave type's carry-forward cap (0 = no carry-forward).
 * Recomputed from the previous year's row every run, so carry-forward is
 * idempotent — running it twice can never double-count.
 */
export function computeCarryForward(prev: LeaveBalanceTotals, cap: number): number {
  if (!(cap > 0)) return 0
  const remaining = leaveAvailable(prev)
  return Math.max(0, Math.min(cap, remaining))
}
