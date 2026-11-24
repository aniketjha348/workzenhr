import { asNum, daysInMonth, round, type StatutoryConfigs } from "./components"
// ---------------------------------------------------------------------------
// Surcharge with marginal relief (config-driven thresholds; used by TDS).
// ---------------------------------------------------------------------------
function computeSurcharge(
  taxable: number,
  slabs: Array<{ from?: number; rate?: number }>,
  slabTaxFn: (x: number) => number,
): { rate: number; surcharge: number; relief: number } {
  let applicable: { from: number; rate: number } | null = null
  for (const s of slabs) {
    const from = asNum(s.from)
    if (taxable > from) applicable = { from, rate: asNum(s.rate) }
  }
  if (!applicable) return { rate: 0, surcharge: 0, relief: 0 }
  const baseTax = slabTaxFn(taxable)
  const rawSurcharge = (baseTax * applicable.rate) / 100
  const taxAtThreshold = slabTaxFn(applicable.from)
  // Marginal relief: income above the threshold must not be eaten entirely by surcharge
  const capped = Math.min(baseTax + rawSurcharge, taxAtThreshold + (taxable - applicable.from))
  const surcharge = Math.max(0, Math.min(rawSurcharge, capped - baseTax))
  const relief = Math.max(0, rawSurcharge - surcharge)
  return { rate: applicable.rate, surcharge: round(surcharge), relief: round(relief) }
}


export interface RuleRowLike {
  key: string
  version: number
  effectiveFrom: string // YYYY-MM-DD
  isActive: boolean
  config: string // JSON
}

export function pickEffectiveRules(rows: RuleRowLike[], period: string): { map: StatutoryConfigs; stamps: Record<string, { version: number; effectiveFrom: string }> } {
  const periodStart = `${period}-01`
  const map: StatutoryConfigs = {}
  const stamps: Record<string, { version: number; effectiveFrom: string }> = {}
  for (const r of rows) {
    if (!r.isActive || r.effectiveFrom > periodStart) continue
    const prev = stamps[r.key]
    if (!prev || r.effectiveFrom > prev.effectiveFrom || (r.effectiveFrom === prev.effectiveFrom && r.version > prev.version)) {
      try {
        map[r.key] = JSON.parse(r.config)
      } catch {
        throw new Error(`Invalid JSON in payroll rule ${r.key} v${r.version}`)
      }
      stamps[r.key] = { version: r.version, effectiveFrom: r.effectiveFrom }
    }
  }
  return { map, stamps }
}

/**
 * Days of a period an employee was NOT on payroll due to joining mid-month
 * (or exit). Joining/exit day itself counts as worked. Returns the number of
 * unworked days; the caller folds these into lopDays.
 */
export function fiscalYearStart(period: string): string {
  const [year, month] = period.split("-").map(Number)
  return `${month >= 4 ? year : year - 1}-04-01`
}

export function monthsRemainingInFiscalYear(period: string, joiningDate?: string | null, exitDate?: string | null): number {
  const [year, month] = period.split("-").map(Number)
  const fyStartYear = month >= 4 ? year : year - 1
  const currentIndex = (year - fyStartYear) * 12 + month - 4
  let remaining = 12 - currentIndex
  if (joiningDate && joiningDate > `${period}-01`) {
    const join = new Date(`${joiningDate}T00:00:00Z`)
    const joinIndex = (join.getUTCFullYear() - fyStartYear) * 12 + join.getUTCMonth() - 3
    remaining = Math.min(remaining, 12 - Math.max(currentIndex, joinIndex))
  }
  if (exitDate) {
    const exit = new Date(`${exitDate}T00:00:00Z`)
    const exitIndex = (exit.getUTCFullYear() - fyStartYear) * 12 + exit.getUTCMonth() - 3
    remaining = Math.min(remaining, Math.max(1, exitIndex - currentIndex + 1))
  }
  return Math.max(1, Math.min(12, remaining))
}

export function unworkedDaysForPeriod(period: string, joiningDate?: string | null, exitDate?: string | null): number {
  const dim = daysInMonth(period)
  const start = `${period}-01`
  const end = `${period}-${String(dim).padStart(2, "0")}`
  let days = 0
  if (joiningDate) {
    if (joiningDate > end) return dim // joined after the period — skip the employee entirely
    if (joiningDate > start) days += Math.min(dim, Number(joiningDate.slice(8, 10)) - 1)
  }
  if (exitDate) {
    if (exitDate < start) return dim // exited before the period — skip the employee entirely
    if (exitDate >= start && exitDate <= end) days += dim - Number(exitDate.slice(8, 10))
  }
  return Math.min(dim, Math.max(0, days))
}

