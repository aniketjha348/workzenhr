// Attendance status dot colours — moved verbatim from the old
// `components/tenant/timemoney/helpers.ts` (plan §6 split: the attendance
// parts of the time-and-money helpers land with the attendance module).
// Mirrors the attendance status palette used by month grids and chips.

const ATT_DOTS: Record<string, string> = {
  PRESENT: "#059669",
  LATE: "#d97706",
  ABSENT: "#e11d48",
  ON_LEAVE: "#7c3aed",
  HALF_DAY: "#ea580c",
  HOLIDAY: "#0d9488",
};

export function attStatusDot(status: string | null | undefined): string {
  return ATT_DOTS[status ?? ""] ?? "#a1a1aa";
}
