// Pure date-string helpers ("YYYY-MM-DD") — split from the lifecycle `_lib`
// (plan §6, Wave 10; §13.4 target `shared/utils/date-utils.ts`). The
// timemoney `helpers.ts` date parts merge into this file in W11 (plan §6).
// Zero server imports — safe on both sides.

/** dateStr + N days, e.g. template due dates (joining/LWD + offsetDays). */
export function addDaysStr(dateStr: string, days: number): string {
  const [y, m, d] = dateStr.split("-").map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + days));
  return `${dt.getUTCFullYear()}-${String(dt.getUTCMonth() + 1).padStart(2, "0")}-${String(dt.getUTCDate()).padStart(2, "0")}`;
}

export function todayStr(): string {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
}

/** dateStr + N months, clamping the day to the target month's last day (Jan 31 + 1 → Feb 29). */
export function addMonthsStr(dateStr: string, months: number): string {
  const [y, m, d] = dateStr.split("-").map(Number);
  const total = m - 1 + months;
  const ty = y + Math.floor(total / 12);
  const tm = ((total % 12) + 12) % 12 + 1; // 1..12, safe for negatives
  const lastDay = new Date(Date.UTC(ty, tm, 0)).getUTCDate();
  return `${ty}-${String(tm).padStart(2, "0")}-${String(Math.min(d, lastDay)).padStart(2, "0")}`;
}

/** Whole days from `fromStr` to `toStr` (positive when toStr is in the future). */
export function diffDays(fromStr: string, toStr: string): number {
  return Math.round((Date.parse(`${toStr}T00:00:00Z`) - Date.parse(`${fromStr}T00:00:00Z`)) / 86400000);
}

// ---------------------------------------------------------------------------
// Calendar / month parts (plan §6, Wave 11 split of the old
// `components/tenant/timemoney/helpers.ts` — moved verbatim, no behaviour
// change). Attendance, leave and payroll month grids share these.
// ---------------------------------------------------------------------------

export const MONTH_NAMES = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];

/** Monday-first weekday header labels. */
export const WEEKDAYS_MON = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

export function pad2(n: number): string {
  return String(n).padStart(2, "0");
}

function toLocalDateStr(d: Date): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

/** "2026-11" for the given (or current) date. */
export function monthStr(d: Date = new Date()): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}`;
}

/** Shift a "YYYY-MM" value by delta months (clamped to a valid month). */
export function shiftMonth(month: string, delta: number): string {
  const [y, m] = month.split("-").map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return monthStr(d);
}

/** "November 2026" from a "YYYY-MM" value. */
export function monthLabel(month: string): string {
  const [y, m] = month.split("-").map(Number);
  return `${MONTH_NAMES[m - 1]} ${y}`;
}

/** "November 2026" from numeric period fields. */
export function periodLabel(month?: number | null, year?: number | null): string {
  if (!month || !year) return "—";
  return `${MONTH_NAMES[month - 1]} ${year}`;
}

/** Calendar date + N days ("YYYY-MM-DD"). */
export function addDays(dateStr: string, days: number): string {
  const d = new Date(`${dateStr}T00:00:00`);
  d.setDate(d.getDate() + days);
  return toLocalDateStr(d);
}

/** All calendar dates of a "YYYY-MM" month. */
export function monthDates(month: string): string[] {
  const [y, m] = month.split("-").map(Number);
  const days = new Date(y, m, 0).getDate();
  return Array.from({ length: days }, (_, i) => `${month}-${pad2(i + 1)}`);
}

/**
 * Calendar cells for a month grid (Monday-first): null for the leading
 * blanks, then every date of the month. Trailing blanks are omitted — the
 * 7-col grid handles the ragged final week.
 */
export function monthGridCells(month: string): (string | null)[] {
  const dates = monthDates(month);
  const first = new Date(`${dates[0]}T00:00:00`);
  // JS getDay(): 0=Sun..6=Sat → Monday-first offset
  const lead = (first.getDay() + 6) % 7;
  return [...Array.from({ length: lead }, () => null), ...dates];
}

/** "HH:MM" (browser-local) from an ISO timestamp, "" when null. */
export function timeInputValue(iso: string | null | undefined): string {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return `${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
}

/**
 * ISO timestamp for a calendar date + "HH:MM" local time — what the
 * attendance correction endpoints expect for requested punches.
 */
export function isoFromDateTime(date: string, time: string): string {
  return new Date(`${date}T${time}:00`).toISOString();
}
