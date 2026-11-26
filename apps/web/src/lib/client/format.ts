// Formatting + shared domain constants (server- and client-safe)
export const INR = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 })
export const INR2 = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 2 })

export function money(n: number | null | undefined): string {
  if (n == null || !Number.isFinite(n)) return "—"
  return INR.format(n)
}

export function compactMoney(n: number | null | undefined): string {
  if (n == null || !Number.isFinite(n)) return "—"
  const sign = n < 0 ? "-" : ""
  const abs = Math.abs(n)
  if (abs >= 10000000) return `${sign}₹${(abs / 10000000).toFixed(1)}Cr`
  if (abs >= 100000) return `${sign}₹${(abs / 100000).toFixed(1)}L`
  if (abs >= 1000) return `${sign}₹${(abs / 1000).toFixed(1)}k`
  return `${sign}₹${abs}`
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
  if (!period) return "—"
  const match = /^(\d{4})-(\d{1,2})$/.exec(period.trim())
  if (!match) return period
  const y = Number(match[1])
  const m = Number(match[2])
  if (!Number.isInteger(y) || m < 1 || m > 12) return period
  const dt = new Date(y, m - 1, 1)
  if (isNaN(dt.getTime())) return period
  return dt.toLocaleDateString("en-IN", { month: "long", year: "numeric" })
}

export function initials(name: string): string {
  if (!name) return ""
  return name
    .trim()
    .split(/\s+/)
    .filter(Boolean)
    .map((p) => p[0])
    .slice(0, 2)
    .join("")
    .toUpperCase()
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

const POSITIVE_CLS = "bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-950/60 dark:text-emerald-300 dark:ring-emerald-500/30"
const WARNING_CLS = "bg-amber-50 text-amber-700 ring-amber-600/20 dark:bg-amber-950/60 dark:text-amber-300 dark:ring-amber-500/30"
const DANGER_CLS = "bg-rose-50 text-rose-700 ring-rose-600/20 dark:bg-rose-950/60 dark:text-rose-300 dark:ring-rose-500/30"
const NEUTRAL_CLS = "bg-stone-100 text-stone-600 ring-stone-400/25 dark:bg-stone-800 dark:text-stone-300 dark:ring-stone-600/40"
const MUTED_CLS = "bg-stone-100 text-stone-500 ring-stone-400/20 dark:bg-stone-800/80 dark:text-stone-400 dark:ring-stone-600/30"

export const STATUS_COLORS: Record<string, string> = {
  ACTIVE: POSITIVE_CLS,
  TRIALING: WARNING_CLS,
  SUSPENDED: DANGER_CLS,
  DELETED: MUTED_CLS,
  PAST_DUE: WARNING_CLS,
  CANCELLED: MUTED_CLS,
  PENDING: WARNING_CLS,
  APPROVED: POSITIVE_CLS,
  REJECTED: DANGER_CLS,
  DRAFT: NEUTRAL_CLS,
  PAID: POSITIVE_CLS,
  COMPLETED: POSITIVE_CLS,
  SCHEDULED: NEUTRAL_CLS,
  OPEN: POSITIVE_CLS,
  ON_HOLD: WARNING_CLS,
  CLOSED: MUTED_CLS,
  HIRED: POSITIVE_CLS,
  OFFER: POSITIVE_CLS,
  INTERVIEW: NEUTRAL_CLS,
  SCREENING: NEUTRAL_CLS,
  APPLIED: NEUTRAL_CLS,
  REJECTED_APP: DANGER_CLS,
  PRESENT: POSITIVE_CLS,
  LATE: WARNING_CLS,
  ABSENT: DANGER_CLS,
  LEAVE: NEUTRAL_CLS,
  ON_LEAVE: NEUTRAL_CLS,
  HALF_DAY: WARNING_CLS,
  NOT_MARKED: MUTED_CLS,
  HOLIDAY: NEUTRAL_CLS,
  WEEKEND: MUTED_CLS,
  ACHIEVED: POSITIVE_CLS,
  AT_RISK: WARNING_CLS,
  INVITED: WARNING_CLS,
  FAILED: DANGER_CLS,
  REFUNDED: NEUTRAL_CLS,
  URGENT: DANGER_CLS,
  HIGH: WARNING_CLS,
  NORMAL: NEUTRAL_CLS,
  PROBATION: WARNING_CLS,
  NOTICE_PERIOD: WARNING_CLS,
  EXITED: MUTED_CLS,
  TERMINATED: DANGER_CLS,
  INACTIVE: MUTED_CLS,
  FULL_TIME: NEUTRAL_CLS,
  PART_TIME: NEUTRAL_CLS,
  CONTRACT: NEUTRAL_CLS,
  INTERN: NEUTRAL_CLS,
  SUCCESS: POSITIVE_CLS,
  WARNING: WARNING_CLS,
  ERROR: DANGER_CLS,
  INFO: NEUTRAL_CLS,
}

const STATUS_DOTS: Record<string, string> = {
  ACTIVE: "bg-emerald-600 dark:bg-emerald-400",
  TRIALING: "bg-amber-600 dark:bg-amber-400",
  SUSPENDED: "bg-rose-600 dark:bg-rose-400",
  DELETED: "bg-stone-400",
  PAST_DUE: "bg-amber-600 dark:bg-amber-400",
  CANCELLED: "bg-stone-400",
  PENDING: "bg-amber-600 dark:bg-amber-400",
  APPROVED: "bg-emerald-600 dark:bg-emerald-400",
  REJECTED: "bg-rose-600 dark:bg-rose-400",
  DRAFT: "bg-stone-400",
  PAID: "bg-emerald-600 dark:bg-emerald-400",
  COMPLETED: "bg-emerald-600 dark:bg-emerald-400",
  SCHEDULED: "bg-stone-400",
  OPEN: "bg-emerald-600 dark:bg-emerald-400",
  ON_HOLD: "bg-amber-600 dark:bg-amber-400",
  CLOSED: "bg-stone-400",
  HIRED: "bg-emerald-600 dark:bg-emerald-400",
  OFFER: "bg-emerald-600 dark:bg-emerald-400",
  INTERVIEW: "bg-stone-400",
  SCREENING: "bg-stone-400",
  APPLIED: "bg-stone-400",
  REJECTED_APP: "bg-rose-600 dark:bg-rose-400",
  PRESENT: "bg-emerald-600 dark:bg-emerald-400",
  LATE: "bg-amber-600 dark:bg-amber-400",
  ABSENT: "bg-rose-600 dark:bg-rose-400",
  LEAVE: "bg-stone-400",
  ON_LEAVE: "bg-stone-400",
  HALF_DAY: "bg-amber-600 dark:bg-amber-400",
  NOT_MARKED: "bg-stone-400",
  HOLIDAY: "bg-stone-400",
  WEEKEND: "bg-stone-400",
  ACHIEVED: "bg-emerald-600 dark:bg-emerald-400",
  AT_RISK: "bg-amber-600 dark:bg-amber-400",
  INVITED: "bg-amber-600 dark:bg-amber-400",
  FAILED: "bg-rose-600 dark:bg-rose-400",
  REFUNDED: "bg-stone-400",
  URGENT: "bg-rose-600 dark:bg-rose-400",
  HIGH: "bg-amber-600 dark:bg-amber-400",
  NORMAL: "bg-stone-400",
  PROBATION: "bg-amber-600 dark:bg-amber-400",
  NOTICE_PERIOD: "bg-amber-600 dark:bg-amber-400",
  EXITED: "bg-stone-400",
  TERMINATED: "bg-rose-600 dark:bg-rose-400",
  INACTIVE: "bg-stone-400",
  FULL_TIME: "bg-stone-400",
  PART_TIME: "bg-stone-400",
  CONTRACT: "bg-stone-400",
  INTERN: "bg-stone-400",
  SUCCESS: "bg-emerald-600 dark:bg-emerald-400",
  WARNING: "bg-amber-600 dark:bg-amber-400",
  ERROR: "bg-rose-600 dark:bg-rose-400",
  INFO: "bg-stone-400",
}

export const STATUS_LABELS: Record<string, string> = {
  ACTIVE: "Active",
  TRIALING: "Trialing",
  SUSPENDED: "Suspended",
  DELETED: "Deleted",
  PAST_DUE: "Past Due",
  CANCELLED: "Cancelled",
  PENDING: "Pending",
  APPROVED: "Approved",
  REJECTED: "Rejected",
  DRAFT: "Draft",
  PAID: "Paid",
  COMPLETED: "Completed",
  SCHEDULED: "Scheduled",
  OPEN: "Open",
  ON_HOLD: "On Hold",
  CLOSED: "Closed",
  HIRED: "Hired",
  OFFER: "Offer",
  INTERVIEW: "Interview",
  SCREENING: "Screening",
  APPLIED: "Applied",
  REJECTED_APP: "Rejected",
  PRESENT: "Present",
  LATE: "Late",
  ABSENT: "Absent",
  LEAVE: "Leave",
  ON_LEAVE: "On Leave",
  HALF_DAY: "Half Day",
  NOT_MARKED: "Not Marked",
  HOLIDAY: "Holiday",
  WEEKEND: "Weekend",
  ACHIEVED: "Achieved",
  AT_RISK: "At Risk",
  INVITED: "Invited",
  FAILED: "Failed",
  REFUNDED: "Refunded",
  URGENT: "Urgent",
  HIGH: "High",
  NORMAL: "Normal",
  PROBATION: "Probation",
  NOTICE_PERIOD: "Notice Period",
  EXITED: "Exited",
  TERMINATED: "Terminated",
  INACTIVE: "Inactive",
  FULL_TIME: "Full-Time",
  PART_TIME: "Part-Time",
  CONTRACT: "Contract",
  INTERN: "Intern",
  SUCCESS: "Success",
  WARNING: "Warning",
  ERROR: "Error",
  INFO: "Info",
}

export function statusClass(s: string): string {
  return STATUS_COLORS[s] || NEUTRAL_CLS
}

export function statusDotClass(s: string): string {
  return STATUS_DOTS[s] || "bg-stone-400"
}

export function statusLabel(s: string): string {
  if (!s) return "—"
  if (STATUS_LABELS[s]) return STATUS_LABELS[s]
  return s
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/\b\w/g, (c) => c.toUpperCase())
}
