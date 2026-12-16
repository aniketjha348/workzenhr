// Attendance record helpers — moved verbatim from the old
// `components/tenant/timemoney/helpers.ts` (plan §6 split: the attendance
// parts of the time-and-money helpers land with the attendance module).
import type { AttendanceRecordDTO } from "@/modules/attendance/types";

/** Map of attendance records keyed by their date (for month grids). */
export function recordsByDate(records: AttendanceRecordDTO[]): Map<string, AttendanceRecordDTO> {
  return new Map(records.map((r) => [r.date, r]));
}
