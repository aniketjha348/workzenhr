// Working-day count for leave requests — moved verbatim from the old
// `components/tenant/timemoney/helpers.ts` (plan §6 split: the leave parts
// of the time-and-money helpers land with the leave module).
// The tenant's weekly-off configuration is applied here exactly as before;
// the server-side twin (`countLeaveDays` in `@/shared/utils/hr-logic`) is a
// separate implementation and is NOT merged into this one.
import { DEFAULT_WEEKLY_OFF_DAYS } from "@/shared/utils/hr-logic";

/** 0 when start/endDate invalid; counts days excluding the tenant's weekly-off days (default Sunday) and holidays. */
export function countWorkingDays(start: string | null | undefined, end: string | null | undefined, holidays: Iterable<string> = [], weeklyOffDays: readonly number[] = DEFAULT_WEEKLY_OFF_DAYS): number {
  if (!start || !end || start > end) return 0;
  const holidaySet = new Set(holidays);
  const weeklyOff = new Set(weeklyOffDays);
  const cursor = new Date(`${start}T00:00:00`);
  const last = new Date(`${end}T00:00:00`);
  let count = 0;
  while (cursor <= last) {
    const dow = cursor.getDay();
    const date = `${cursor.getFullYear()}-${String(cursor.getMonth() + 1).padStart(2, "0")}-${String(cursor.getDate()).padStart(2, "0")}`;
    if (!weeklyOff.has(dow) && !holidaySet.has(date)) count += 1;
    cursor.setDate(cursor.getDate() + 1);
  }
  return count;
}
