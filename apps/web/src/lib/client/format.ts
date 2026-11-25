"use client"
// formatting + shared constants
export const INR = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 })
export const INR2 = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 2 })

export function money(n: number | null | undefined): string {
  if (n == null) return "—"
  return INR.format(n)
}

export function compactMoney(n: number): string {
  if (n >= 10000000) return `₹${(n / 10000000).toFixed(1)}Cr`
  if (n >= 100000) return `₹${(n / 100000).toFixed(1)}L`
  if (n >= 1000) return `₹${(n / 1000).toFixed(1)}k`
  return `₹${n}`
}

/** Today's date as YYYY-MM-DD in the browser's timezone (never UTC). */
export function localDateInput(d: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, "0")
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

export function fmtDate(d: string | null | undefined): string {
  if (!d) return "—"
  const dt = new Date(d)
  if (isNaN(dt.getTime())) return d
  return dt.toLocaleDateString("en-IN", { day: "numeric", month: "short", year: "numeric" })
}

export function fmtDateTime(d: string | Date | null | undefined): string {
  if (!d) return "—"
  const dt = new Date(d)
  if (isNaN(dt.getTime())) return String(d)
  return dt.toLocaleString("en-IN", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })
}

export function periodLabel(period: string): string {
  const [y, m] = period.split("-").map(Number)
  return new Date(y, m - 1, 1).toLocaleDateString("en-IN", { month: "long", year: "numeric" })
}

export function initials(name: string): string {
  return name.split(/\s+/).map((p) => p[0]).slice(0, 2).join("").toUpperCase()
}

// Avatar fills stay inside the sanctioned palette families (emerald / stone
// shades only — no reds, ambers, teals or off-palette hues) so people chips
// read as a designed system rather than random pastel noise.
const AVATAR_COLORS = ["bg-emerald-600", "bg-emerald-800", "bg-stone-600", "bg-stone-800"]
export function avatarColor(seed: string): string {
  let h = 0
  for (const c of seed) h = (h * 31 + c.charCodeAt(0)) % 9973
  return AVATAR_COLORS[h % AVATAR_COLORS.length]
}

export const STATUS_COLORS: Record<string, string> = {
  ACTIVE: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  TRIALING: "bg-amber-50 text-amber-700 ring-amber-600/20",
  SUSPENDED: "bg-rose-50 text-rose-700 ring-rose-600/20",
  DELETED: "bg-stone-100 text-stone-500 ring-stone-400/20",
  PAST_DUE: "bg-amber-50 text-amber-700 ring-amber-600/20",
  CANCELLED: "bg-stone-100 text-stone-500 ring-stone-400/20",
  PENDING: "bg-amber-50 text-amber-700 ring-amber-600/20",
  APPROVED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  REJECTED: "bg-rose-50 text-rose-700 ring-rose-600/20",
  DRAFT: "bg-stone-100 text-stone-600 ring-stone-400/20",
  PAID: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  COMPLETED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  SCHEDULED: "bg-stone-100 text-stone-600 ring-stone-400/20",
  OPEN: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  ON_HOLD: "bg-amber-50 text-amber-700 ring-amber-600/20",
  CLOSED: "bg-stone-100 text-stone-500 ring-stone-400/20",
  HIRED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  OFFER: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  INTERVIEW: "bg-stone-100 text-stone-600 ring-stone-400/20",
  SCREENING: "bg-stone-100 text-stone-600 ring-stone-400/20",
  APPLIED: "bg-stone-100 text-stone-600 ring-stone-400/20",
  REJECTED_APP: "bg-rose-50 text-rose-700 ring-rose-600/20",
  PRESENT: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  LATE: "bg-amber-50 text-amber-700 ring-amber-600/20",
  ABSENT: "bg-rose-50 text-rose-700 ring-rose-600/20",
  LEAVE: "bg-stone-100 text-stone-600 ring-stone-400/20",
  HALF_DAY: "bg-amber-50 text-amber-700 ring-amber-600/20",
  NOT_MARKED: "bg-stone-100 text-stone-500 ring-stone-400/20",
  ACHIEVED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  AT_RISK: "bg-amber-50 text-amber-700 ring-amber-600/20",
  INVITED: "bg-amber-50 text-amber-700 ring-amber-600/20",
  FAILED: "bg-rose-50 text-rose-700 ring-rose-600/20",
  URGENT: "bg-rose-50 text-rose-700 ring-rose-600/20",
  HIGH: "bg-amber-50 text-amber-700 ring-amber-600/20",
  NORMAL: "bg-stone-100 text-stone-600 ring-stone-400/20",
}

export function statusClass(s: string): string {
  return STATUS_COLORS[s] || "bg-stone-100 text-stone-600 ring-stone-400/20"
}
