// Leave color keys + palette lookup — extracted verbatim from
// `components/tenant/timemoney/helpers.ts` (plan §6: the leave parts of
// helpers land in the leave module in W12; the helpers copy remains for
// attendance/payroll consumers until the W11 split deletes it).
// Single hex source for the whole app (Task F / L1): `LeaveTypePill`'s
// `leaveHex` (dashboard/ESS/reports consumers) delegates to `leaveColor`
// here instead of mirroring a second copy.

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

// Darker text-bearing shades (Task F / M3+M4): one step darker than the
// identity hex, so white text on them (calendar chips) and the shade as
// text on its own 8% tint (type pill) both clear WCAG AA 4.5:1 — identity
// hexes only reach 2.92–4.40:1 in those pairings. Computed ratios and
// the zinc exception (its identity #71717a is zinc-500, hence -600 here,
// vs -700 steps elsewhere) are recorded in the Task F report.
const LEAVE_COLOR_TEXT: Record<string, string> = {
  emerald: "#047857",
  teal: "#0f766e",
  rose: "#be123c",
  zinc: "#52525b",
  amber: "#b45309",
};

export function leaveColorText(colorKey: string | null | undefined): string {
  return LEAVE_COLOR_TEXT[colorKey ?? ""] ?? LEAVE_COLOR_TEXT.zinc;
}
