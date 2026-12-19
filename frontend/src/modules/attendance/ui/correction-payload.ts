// Correction dialog payload builder (pure, client-safe; unit-tested in
// tests/unit/attendance-correction-payload.test.ts).
//
// The dialog has one date input per punch ("HH:MM") but an attendance record
// can span midnight: a night shift's check-out lives on the NEXT calendar
// date and a post-midnight check-in does too. Rebuilding both punches on the
// record's date silently moved those instants by a day, and rolling an
// earlier check-out into the next day turned a mistyped day-shift time into a
// ~23-hour session that the server happily approved.
import { isoFromDateTime } from "@/shared/utils/date-utils";
import { toDateStr } from "@/shared/utils/hr-logic";

export interface CorrectionTargetRecord {
  id: string;
  /** Attendance (shift) date, "YYYY-MM-DD". */
  date: string;
  checkIn: string | null;
  checkOut: string | null;
}

export interface CorrectionBody {
  attendanceId: string;
  reason: string;
  requestedCheckIn?: string;
  requestedCheckOut?: string;
  /** Optional http(s) link to supporting evidence (binary upload deferred). */
  evidenceUrl?: string;
}

/** Local calendar date of a stored punch, falling back to the record date. */
function punchDate(iso: string | null, fallback: string): string {
  if (!iso) return fallback;
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? fallback : toDateStr(d);
}

/**
 * Body for POST /attendance/corrections from the dialog's time inputs.
 *
 * Each entered time is anchored to the calendar date the record already
 * stores for that punch instead of always the record date, so an untouched
 * time round-trips to the same instant. The check-out is never rolled
 * forward here: the server normalizes a same-date check-out for overnight
 * shifts (and rejects out <= in for day shifts), which is the only place the
 * shift is known.
 */
export function buildCorrectionBody(
  record: CorrectionTargetRecord,
  checkIn: string,
  checkOut: string,
  reason: string,
  evidenceUrl?: string
): CorrectionBody {
  const body: CorrectionBody = { attendanceId: record.id, reason: reason.trim() };
  if (checkIn) body.requestedCheckIn = isoFromDateTime(punchDate(record.checkIn, record.date), checkIn);
  if (checkOut) body.requestedCheckOut = isoFromDateTime(punchDate(record.checkOut, record.date), checkOut);
  const evidence = evidenceUrl?.trim();
  if (evidence) body.evidenceUrl = evidence;
  return body;
}
