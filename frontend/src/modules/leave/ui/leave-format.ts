// Leave day-count formatting (V16 fractional days).
//
// Day amounts are decimals on the wire (BigDecimal): half-day requests debit
// 0.5 and balances can carry .5 remainders. There is no day formatter in the
// shared format utils, so the leave module owns this one: integers render as
// before ("12"), exact halves use the ½ glyph ("½", "1½", "-½"), and any
// other fraction keeps up to two decimals without trailing zeros ("2.25").
// Backend BigDecimals may arrive as JS numbers or numeric strings depending
// on payload, so both are accepted (same tolerance as the accrual fields).

/** Formats a (possibly fractional) leave-day amount, e.g. 0.5 -> "½", 2 -> "2". */
export function formatLeaveDays(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === "") return "—";
  const n = typeof value === "string" ? Number(value) : value;
  if (!Number.isFinite(n)) return "—";
  const rounded = Math.round(n * 100) / 100;
  if (rounded === 0) return "0";
  const sign = rounded < 0 ? "-" : "";
  const abs = Math.abs(rounded);
  const whole = Math.floor(abs);
  const frac = Math.round((abs - whole) * 100);
  if (frac === 0) return `${sign}${whole}`;
  if (frac === 50) return whole === 0 ? `${sign}½` : `${sign}${whole}½`;
  const body = abs.toFixed(2).replace(/\.?0+$/, "");
  return `${sign}${body}`;
}

/** `formatLeaveDays` plus the correctly pluralised unit, e.g. "½ day", "1½ days". */
export function leaveDaysLabel(value: number | string | null | undefined): string {
  const n = typeof value === "string" ? Number(value) : value;
  const abs = typeof n === "number" && Number.isFinite(n) ? Math.abs(Math.round(n * 100) / 100) : NaN;
  const singular = abs === 1 || abs === 0.5;
  return `${formatLeaveDays(value)} day${singular ? "" : "s"}`;
}
