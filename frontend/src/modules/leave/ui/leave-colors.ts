// Leave color keys + palette lookup — extracted verbatim from
// `components/tenant/timemoney/helpers.ts` (plan §6: the leave parts of
// helpers land in the leave module in W12; the helpers copy remains for
// attendance/payroll consumers until the W11 split deletes it).
// `leaveHex` (people/leave-ui, used by dashboard/ESS) is NOT extracted
// here — those consumers are unmoved and still import it from there.

export const LEAVE_COLOR_KEYS = ["emerald", "teal", "rose", "zinc", "amber"] as const;

const LEAVE_COLORS: Record<string, string> = {
  emerald: "#059669",
  teal: "#0d9488",
  rose: "#e11d48",
  zinc: "#71717a",
  amber: "#d97706",
};

export function leaveColor(colorKey: string | null | undefined): string {
  return LEAVE_COLORS[colorKey ?? ""] ?? "#71717a";
}
