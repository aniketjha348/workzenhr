// WorkZen HR — shared financial-year helpers (Apr–Mar), used by payroll UI.

export function currentFinancialYear(d = new Date()): string {
  const y = d.getMonth() + 1 >= 4 ? d.getFullYear() : d.getFullYear() - 1;
  return `${y}-${String(y + 1).slice(2)}`;
}

/** Financial-year label ("2026-27") for a calendar year/month. */
export function financialYearOf(year: number, month: number): string {
  const start = month >= 4 ? year : year - 1;
  return `${start}-${String(start + 1).slice(2)}`;
}

export function currentQuarter(d = new Date()): number {
  const m = d.getMonth() + 1;
  if (m >= 4 && m <= 6) return 1;
  if (m >= 7 && m <= 9) return 2;
  if (m >= 10 && m <= 12) return 3;
  return 4;
}

/** Position of a calendar month inside the financial year: Apr=1 … Mar=12. */
export function fyMonthIndex(month: number): number {
  return month >= 4 ? month - 3 : month + 9;
}

/** Calendar year in which the financial year containing year/month starts. */
export function fyStartYear(year: number, month: number): number {
  return month >= 4 ? year : year - 1;
}

/** Calendar months of the financial year preceding year/month (oldest first). */
export function fyMonthsBefore(year: number, month: number): { year: number; month: number }[] {
  const start = fyStartYear(year, month);
  const out: { year: number; month: number }[] = [];
  for (let i = 1; i < fyMonthIndex(month); i++) {
    const m = i + 3 <= 12 ? i + 3 : i - 9;
    out.push({ year: m >= 4 ? start : start + 1, month: m });
  }
  return out;
}

/**
 * Months left in the financial year including the current one, capped by an
 * exit date inside the same FY (a leaver is projected only up to their last
 * working month). Always at least 1.
 */
export function remainingMonthsInFy(year: number, month: number, exitDate?: string | null): number {
  const start = fyStartYear(year, month);
  const elapsed = fyMonthIndex(month) - 1;
  let remaining = 12 - elapsed;
  if (exitDate) {
    const [ey, em] = exitDate.split("-").map(Number);
    if (Number.isFinite(ey) && Number.isFinite(em) && fyStartYear(ey, em) === start) {
      remaining = Math.min(remaining, fyMonthIndex(em) - elapsed);
    }
  }
  return Math.max(1, Math.min(12, remaining));
}
