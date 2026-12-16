// WorkZen HR — pure HR business logic (client-safe).
import { dateInTimezone, timeInTimezone, zonedDateTimeToDate } from "@/shared/utils/timezone";

/**
 * Days carried into the next leave year from the previous year's balance:
 * leftover (entitled + already-carried − used; pending is ignored, matching
 * the historical behaviour) capped by the type's carryForwardCap. One shared
 * implementation so balances, ESS, request validation, employee detail and
 * F&F encashment can never disagree.
 *
 * PRECONDITION (BE-N11): `prev.carriedForward` must be the *computed*
 * carry-forward INTO prev's year — i.e. callers fold the whole contiguous
 * prior-year chain forward (see `carriedForwardFromChain` in
 * modules/leave/calculators/leave-balance) so year-1 leftovers compound into
 * year 3+. Passing a raw DB row reads the stored `carriedForward` column,
 * which the app never writes (always 0), and yields only the single-year
 * result. That legacy single-year behaviour is preserved here unchanged —
 * callers that pass raw rows are migrated separately.
 */
export function carryForwardDays(
  prev: { entitled: number; used: number; carriedForward?: number } | null | undefined,
  cap: number | null | undefined
): number {
  if (!prev) return 0;
  const remaining = Math.max(0, prev.entitled + (prev.carriedForward ?? 0) - prev.used);
  return Math.max(0, Math.min(remaining, cap ?? Number.POSITIVE_INFINITY));
}

/** Parse "HH:MM" into minutes since midnight. */
export function hhmmToMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(":").map((x) => parseInt(x, 10));
  return (h || 0) * 60 + (m || 0);
}

/** Shift duration in minutes (handles overnight shifts ending past midnight). */
export function shiftDurationMinutes(startTime: string, endTime: string): number {
  const start = hhmmToMinutes(startTime);
  let end = hhmmToMinutes(endTime);
  if (end <= start) end += 24 * 60;
  return end - start;
}

/** True when the shift ends at/after midnight (endTime <= startTime). */
export function isOvernightShift(startTime: string, endTime: string): boolean {
  return hhmmToMinutes(endTime) <= hhmmToMinutes(startTime);
}

/** dateStr + N days via UTC components (no server-zone drift). */
export function addDaysStr(dateStr: string, days: number): string {
  const [y, m, d] = dateStr.split("-").map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + days));
  return `${dt.getUTCFullYear()}-${String(dt.getUTCMonth() + 1).padStart(2, "0")}-${String(dt.getUTCDate()).padStart(2, "0")}`;
}

/**
 * The shift ("work") date a punch belongs to. For overnight shifts the
 * post-midnight segment [00:00, endTime) belongs to the previous calendar
 * date's shift (a 01:00 punch on a 22:00–06:00 shift is that night's shift,
 * not the next evening's). Punches in the [endTime, startTime) gap belong to
 * the upcoming shift on the same calendar date.
 *
 * With `timeZone` (tenant IANA zone) the punch's wall date/time in that
 * zone drives attribution; without it the historical server-local logic
 * applies unchanged.
 */
export function shiftDateForPunch(
  punch: Date,
  shift: { startTime: string; endTime: string },
  timeZone?: string
): string {
  if (timeZone) {
    const wallDate = dateInTimezone(punch, timeZone);
    if (isOvernightShift(shift.startTime, shift.endTime)) {
      const tod = hhmmToMinutes(timeInTimezone(punch, timeZone));
      if (tod < hhmmToMinutes(shift.endTime)) return addDaysStr(wallDate, -1);
    }
    return wallDate;
  }
  const d = new Date(punch);
  d.setHours(0, 0, 0, 0);
  if (isOvernightShift(shift.startTime, shift.endTime)) {
    const tod = punch.getHours() * 60 + punch.getMinutes();
    if (tod < hhmmToMinutes(shift.endTime)) d.setDate(d.getDate() - 1);
  }
  return toDateStr(d);
}

/**
 * Roll a check-out that is not after the check-in forward one day for
 * overnight shifts (correction forms submit both punches on the record's
 * calendar date, so a 06:00 out after a 22:00 in arrives "before" the in).
 * Callers still validate the result is strictly after the check-in.
 */
export function normalizeOvernightCheckOut(
  checkIn: Date,
  checkOut: Date,
  shift: { startTime: string; endTime: string },
  timeZone?: string
): Date {
  if (!isOvernightShift(shift.startTime, shift.endTime) || checkOut.getTime() > checkIn.getTime()) {
    return checkOut;
  }
  if (timeZone) {
    // Roll by wall-clock day in the tenant zone (DST-safe), not server-local.
    return zonedDateTimeToDate(
      addDaysStr(dateInTimezone(checkOut, timeZone), 1),
      timeInTimezone(checkOut, timeZone),
      timeZone
    );
  }
  const rolled = new Date(checkOut);
  rolled.setDate(rolled.getDate() + 1);
  return rolled;
}

export function datesBetween(start: string, end: string): string[] {
  const out: string[] = [];
  const startD = new Date(`${start}T00:00:00`);
  const endD = new Date(`${end}T00:00:00`);
  if (Number.isNaN(startD.getTime()) || Number.isNaN(endD.getTime()) || startD > endD) return out;
  const cursor = new Date(startD);
  while (cursor <= endD) {
    out.push(toDateStr(cursor));
    cursor.setDate(cursor.getDate() + 1);
  }
  return out;
}

export function toDateStr(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

/**
 * Tenant weekly-off default (weekday numbers, 0=Sunday..6=Saturday):
 * Sunday only — the historical behavior every tenant keeps until an admin
 * changes Tenant.weeklyOffDays in settings.
 */
export const DEFAULT_WEEKLY_OFF_DAYS: readonly number[] = [0];

/**
 * Coerce an untrusted/stored value into a valid weekly-off list: integers
 * 0–6 only, deduplicated, ascending. `undefined`/`null`/non-array (legacy
 * rows predating the column) fall back to the Sunday default; an explicit
 * empty array (no weekly off) is preserved.
 */
export function normalizeWeeklyOffDays(value: unknown): number[] {
  if (!Array.isArray(value)) return [...DEFAULT_WEEKLY_OFF_DAYS];
  const valid = value.filter(
    (d): d is number => typeof d === "number" && Number.isInteger(d) && d >= 0 && d <= 6
  );
  return [...new Set(valid)].sort((a, b) => a - b);
}

/** Leave days between two dates, excluding the tenant's weekly-off days (default: Sundays) and holidays. */
export function countLeaveDays(
  start: string,
  end: string,
  holidays: string[] = [],
  weeklyOffDays: readonly number[] = DEFAULT_WEEKLY_OFF_DAYS
): number {
  const holidaySet = new Set(holidays);
  const weeklyOff = new Set(weeklyOffDays);
  return datesBetween(start, end).filter((date) => {
    const dow = new Date(`${date}T00:00:00`).getDay();
    return !weeklyOff.has(dow) && !holidaySet.has(date);
  }).length;
}

/** Compute attendance facts from a shift definition and punch times. */
export function attendanceFromShift(
  shift: {
    startTime: string;
    endTime: string;
    graceMinutes: number;
    overtimeAfterMinutes: number;
    breakMinutes?: number;
  },
  checkIn: Date,
  checkOut?: Date | null,
  timeZone?: string
): { status: "PRESENT" | "LATE"; lateMinutes: number; workedMinutes: number | null; overtimeMinutes: number } {
  let scheduledStart: Date;
  if (timeZone) {
    // Tenant-zone anchoring: scheduled start is startTime on the punch's
    // wall date in the zone (previous wall date for a post-midnight
    // overnight punch), so a 09:00 IST shift is never built as 09:00 UTC.
    const wallDate = dateInTimezone(checkIn, timeZone);
    const postMidnight =
      isOvernightShift(shift.startTime, shift.endTime) &&
      hhmmToMinutes(timeInTimezone(checkIn, timeZone)) < hhmmToMinutes(shift.endTime);
    scheduledStart = zonedDateTimeToDate(postMidnight ? addDaysStr(wallDate, -1) : wallDate, shift.startTime, timeZone);
  } else {
    const dayStart = new Date(checkIn);
    dayStart.setHours(0, 0, 0, 0);
    const [sh, sm] = shift.startTime.split(":").map(Number);
    scheduledStart = new Date(dayStart);
    scheduledStart.setHours(sh, sm, 0, 0);
    // Overnight shifts: a post-midnight punch ([00:00, endTime)) belongs to the
    // previous date's shift, so the scheduled start is yesterday's startTime —
    // otherwise a 01:00 arrival on a 22:00–06:00 shift compared against the
    // SAME day's 22:00 and wrongly counted as on time.
    if (isOvernightShift(shift.startTime, shift.endTime)) {
      const tod = checkIn.getHours() * 60 + checkIn.getMinutes();
      if (tod < hhmmToMinutes(shift.endTime)) scheduledStart.setDate(scheduledStart.getDate() - 1);
    }
  }

  const lateMs = checkIn.getTime() - scheduledStart.getTime();
  const lateMinutes = lateMs > 0 ? Math.floor(lateMs / 60000) - shift.graceMinutes : 0;
  const isLate = lateMinutes > 0;

  let workedMinutes: number | null = null;
  let overtimeMinutes = 0;
  if (checkOut) {
    const rawWorked = Math.floor((checkOut.getTime() - checkIn.getTime()) / 60000);
    // Net worked time for reporting: raw span minus the shift's unpaid break
    // (Shift.breakMinutes; 60 fallback for callers that omit it).
    workedMinutes = Math.max(0, rawWorked - (shift.breakMinutes ?? 60));
    const shiftLen = shiftDurationMinutes(shift.startTime, shift.endTime);
    // Overtime is time beyond the scheduled span, so compare the RAW span
    // (not break-deducted workedMinutes) against shiftLen; then apply the
    // overtimeAfterMinutes threshold as before.
    const over = rawWorked - shiftLen;
    overtimeMinutes = over > shift.overtimeAfterMinutes ? over : 0;
  }
  return { status: isLate ? "LATE" : "PRESENT", lateMinutes: isLate ? lateMinutes : 0, workedMinutes, overtimeMinutes };
}

/** Next employee code in a tenant sequence: EMP-0001, EMP-0002 ... */
export function nextEmployeeCode(existingCodes: string[]): string {
  let max = 0;
  for (const code of existingCodes) {
    const m = /^EMP-(\d+)$/.exec(code);
    if (m) max = Math.max(max, parseInt(m[1], 10));
  }
  return `EMP-${String(max + 1).padStart(4, "0")}`;
}

export function monthDates(year: number, month: number): string[] {
  const days = new Date(year, month, 0).getDate();
  return Array.from({ length: days }, (_, i) => `${year}-${String(month).padStart(2, "0")}-${String(i + 1).padStart(2, "0")}`);
}

export function nextBirthday(dateOfBirth: string | null | undefined): { date: string; turning: number } | null {
  if (!dateOfBirth) return null;
  const dob = new Date(`${dateOfBirth}T00:00:00`);
  if (Number.isNaN(dob.getTime())) return null;
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  let next = new Date(today.getFullYear(), dob.getMonth(), dob.getDate());
  if (next < today) next = new Date(today.getFullYear() + 1, dob.getMonth(), dob.getDate());
  const turning = next.getFullYear() - dob.getFullYear();
  return { date: toDateStr(next), turning };
}

export function workAnniversary(joiningDate: string | null | undefined): { date: string; years: number } | null {
  if (!joiningDate) return null;
  const jd = new Date(`${joiningDate}T00:00:00`);
  if (Number.isNaN(jd.getTime())) return null;
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  let next = new Date(today.getFullYear(), jd.getMonth(), jd.getDate());
  if (next < today) next = new Date(today.getFullYear() + 1, jd.getMonth(), jd.getDate());
  const years = next.getFullYear() - jd.getFullYear();
  if (years === 0) return null;
  return { date: toDateStr(next), years };
}

export function monthsBetween(from: { year: number; month: number }, to: { year: number; month: number }): { year: number; month: number }[] {
  const out: { year: number; month: number }[] = [];
  let y = from.year;
  let m = from.month;
  while (y < to.year || (y === to.year && m <= to.month)) {
    out.push({ year: y, month: m });
    m++;
    if (m > 12) {
      m = 1;
      y++;
    }
  }
  return out;
}
