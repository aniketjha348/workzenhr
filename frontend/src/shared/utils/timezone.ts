// Tenant timezone helpers (pure, client-safe).
//
// Business dates (attendance day boundary, leave years, payroll cut-off and
// payment dates, scheduled jobs) are computed in the organisation's IANA
// zone, never in the server's local zone. Timestamps stay UTC in the
// database; date-only values stay "YYYY-MM-DD" strings and are never
// converted. Display formatting converts UTC instants into the zone.
//
// Intl.DateTimeFormat is the conversion primitive: it is available in Node
// and browsers, carries the IANA database, and handles DST correctly.

export const DEFAULT_TENANT_TIMEZONE = "Asia/Kolkata";

/** True when the runtime's IANA database knows this zone. */
export function isValidTimezone(timeZone: string | null | undefined): boolean {
  if (!timeZone) return false;
  try {
    new Intl.DateTimeFormat("en-US", { timeZone });
    return true;
  } catch {
    return false;
  }
}

/** Fallback chain: valid configured zone → Asia/Kolkata. */
export function resolveTimezone(timeZone: string | null | undefined): string {
  return timeZone && isValidTimezone(timeZone) ? timeZone : DEFAULT_TENANT_TIMEZONE;
}

function zonedParts(instant: Date, timeZone: string) {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: resolveTimezone(timeZone),
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  }).formatToParts(instant);
  const get = (type: string) => parts.find((p) => p.type === type)?.value ?? "";
  return { year: get("year"), month: get("month"), day: get("day"), hour: get("hour"), minute: get("minute"), second: get("second") };
}

/** "YYYY-MM-DD" of an instant in the given zone. */
export function dateInTimezone(instant: Date, timeZone: string): string {
  const p = zonedParts(instant, timeZone);
  return `${p.year}-${p.month}-${p.day}`;
}

/** Today's "YYYY-MM-DD" in the given zone. */
export function todayInTimezone(timeZone: string, now: Date = new Date()): string {
  return dateInTimezone(now, timeZone);
}

/** "HH:MM" (24h) of an instant in the given zone. */
export function timeInTimezone(instant: Date, timeZone: string): string {
  const p = zonedParts(instant, timeZone);
  return `${p.hour}:${p.minute}`;
}

/**
 * Display formatting of a UTC instant in the organisation's zone.
 * Defaults to "09 Dec 2026, 14:30".
 */
export function formatDateTimeInTimezone(
  instant: Date | string,
  timeZone: string,
  options: Intl.DateTimeFormatOptions = { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit", hour12: false }
): string {
  const date = typeof instant === "string" ? new Date(instant) : instant;
  if (Number.isNaN(date.getTime())) return "—";
  return new Intl.DateTimeFormat("en-IN", { timeZone: resolveTimezone(timeZone), ...options }).format(date);
}

/** Zone offset (wall clock − instant, ms) at an instant; second-aligned input. */
function zoneOffsetMs(instantMs: number, zone: string): number {
  const p = zonedParts(new Date(instantMs), zone);
  const hour = Number(p.hour);
  // Some runtimes report midnight as hour "24" of the previous day.
  const wallAsUTC = Date.UTC(
    Number(p.year),
    Number(p.month) - 1,
    Number(p.day) + Math.floor(hour / 24),
    hour % 24,
    Number(p.minute),
    Number(p.second)
  );
  return wallAsUTC - instantMs;
}

/**
 * Instant whose wall-clock in `timeZone` is `dateStr` ("YYYY-MM-DD") at
 * `timeStr` ("HH:mm", seconds optional) — the inverse of
 * dateInTimezone/timeInTimezone, for building scheduled instants (shift
 * starts/ends, day boundaries) without server-local date math. Invalid
 * zones fall through resolveTimezone (Asia/Kolkata), matching the helpers
 * above so the round-trip stays consistent. Two-pass offset refinement:
 * the offset at the UTC guess can differ from the offset at the answer
 * across a DST transition; a wall time inside a spring-forward gap has no
 * exact instant and the refined result (just past the gap) is accepted.
 */
export function zonedDateTimeToDate(dateStr: string, timeStr: string, timeZone: string): Date {
  const zone = resolveTimezone(timeZone);
  const [y, mo, d] = dateStr.split("-").map(Number);
  const [hh, mm, ss] = timeStr.split(":").map(Number);
  const desiredAsUTC = Date.UTC(y, mo - 1, d, hh || 0, mm || 0, ss || 0);
  const firstGuess = desiredAsUTC - zoneOffsetMs(desiredAsUTC, zone);
  return new Date(desiredAsUTC - zoneOffsetMs(firstGuess, zone));
}
