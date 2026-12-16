// Payroll-engine payslip summary and working-days calendar (split from payroll-engine.ts).

import { round, type PayslipComputation } from "./payroll-engine-shared";

export function summarizePayslips(payslips: PayslipComputation[]): {
  employeeCount: number;
  totalGross: number;
  totalDeductions: number;
  totalTds: number;
  totalNet: number;
  employerCost: number;
} {
  return {
    employeeCount: payslips.length,
    totalGross: round(payslips.reduce((s, p) => s + p.gross, 0)),
    totalDeductions: round(payslips.reduce((s, p) => s + p.totalDeductions, 0)),
    totalTds: round(payslips.reduce((s, p) => s + p.tds, 0)),
    totalNet: round(payslips.reduce((s, p) => s + p.net, 0)),
    employerCost: round(
      payslips.reduce(
        (s, p) =>
          s +
          p.gross +
          p.employerPf +
          p.employerEsi +
          p.edli +
          p.gratuityProvision +
          p.statutoryBonus +
          (p.lwfEmployer ?? 0) +
          (p.employerContributions ?? 0),
        0
      )
    ),
  };
}

/**
 * Working days in a month = total days minus the tenant's weekly-off days
 * (weekday numbers 0=Sunday..6=Saturday; default [0] = Sundays, the
 * historical behavior) minus tenant holidays.
 */
export function workingDaysForMonth(
  year: number,
  month: number,
  holidays: { date: string }[],
  weeklyOffDays: readonly number[] = [0]
): number {
  const daysInMonth = new Date(year, month, 0).getDate();
  const holidaySet = new Set(holidays.map((h) => h.date));
  const weeklyOff = new Set(weeklyOffDays);
  let working = 0;
  for (let day = 1; day <= daysInMonth; day++) {
    const dateStr = `${year}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
    const dow = new Date(year, month - 1, day).getDay();
    if (!weeklyOff.has(dow) && !holidaySet.has(dateStr)) working++;
  }
  return working;
}
