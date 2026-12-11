// Attendance status dot colours — moved verbatim from the old
// `components/tenant/timemoney/helpers.ts` (plan §6 split: the attendance
// parts of the time-and-money helpers land with the attendance module).
// Mirrors the attendance status palette used by month grids and chips.

// A1 (Task F): dots come from the semantic/chart token layer instead of
// hard-coded hexes, so they adapt to dark mode / tenant branding. Mapping:
// PRESENT/LATE/ABSENT are the semantic success/warning/danger hues; ON_LEAVE
// uses --info (no violet chart token exists — --chart-5 is orange-red and
// would collide with ABSENT); HALF_DAY uses --chart-3; HOLIDAY uses
// --chart-2 (teal, distinct from PRESENT's green); fallback --neutral.
// Fix round 1 (controller palette ruling): --chart-5 (oklch 0.606 0.25 29.5)
// is near-identical to --danger (0.577 0.245 27.325), so it is used for no
// attendance status; HALF_DAY takes --chart-3 instead. --chart-2/-3 keep
// their light values in dark; --success/--warning/--danger/--info/--neutral
// lift in dark (tokens.css semantic layer), so dots stay legible in both.
const ATT_DOTS: Record<string, string> = {
  PRESENT: "var(--success)",
  LATE: "var(--warning)",
  ABSENT: "var(--danger)",
  ON_LEAVE: "var(--info)",
  HALF_DAY: "var(--chart-3)",
  HOLIDAY: "var(--chart-2)",
};

export function attStatusDot(status: string | null | undefined): string {
  return ATT_DOTS[status ?? ""] ?? "var(--neutral)";
}
