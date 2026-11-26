// ---------------------------------------------------------------------------
// Timezone-aware date/time helpers for Indian HR operations.
//
// The attendance module stores dates/times in the tenant's timezone
// (Tenant.timezone, default Asia/Calcutta). Using the browser-less server
// default (UTC in Docker/ECS) silently makes daily punch times off by 5:30
// hours, breaking late-punches, overtime and date rollovers.
// ---------------------------------------------------------------------------
export interface LocalNow {
  date: string // YYYY-MM-DD
  time: string // HH:MM (24h, from the clock of the tenant timezone)
  day: number // getDay() — 0=Sunday
}

export function localNow(tz?: string): LocalNow {
  const zone = tz || "Asia/Kolkata"
  const parts = new Intl.DateTimeFormat("en-IN", {
    timeZone: zone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  }).formatToParts(new Date())
  const v = (t: string) => parts.find((p) => p.type === t)?.value ?? ""
  let hour = v("hour")
  if (hour === "24") hour = "00" // some ICU versions return 24:00 for midnight
  return {
    date: `${v("year")}-${v("month")}-${v("day")}`,
    time: `${hour}:${v("minute")}`,
    day: new Date(`${v("year")}-${v("month")}-${v("day")}T12:00:00Z`).getUTCDay(),
  }
}

export function parseTimeToMinutes(time: string): number {
  const [h, m] = time.split(":").map(Number)
  return (h || 0) * 60 + (m || 0)
}

/** Days in a YYYY-MM period (30/31/28/29; uses the real calendar via Date). */
export function daysInPeriod(period: string): number {
  const y = Number(period.slice(0, 4))
  const m = Number(period.slice(5, 7))
  return new Date(y, m, 0).getUTCDate()
}

/** Adds whole days to a YYYY-MM-DD string (UTC-safe, no timezone shift). */
export function addDaysISO(date: string, days: number): string {
  const base = new Date(date + "T00:00:00Z")
  base.setUTCDate(base.getUTCDate() + days)
  return base.toISOString().slice(0, 10)
}
