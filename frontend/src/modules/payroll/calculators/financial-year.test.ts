import { describe, expect, test } from "bun:test";
import {
  currentFinancialYear,
  currentQuarter,
  financialYearOf,
  fyMonthIndex,
  fyMonthsBefore,
  fyStartYear,
  remainingMonthsInFy,
} from "./financial-year";

describe("financial year helpers", () => {
  test("April starts a new financial year", () => {
    expect(currentFinancialYear(new Date(2026, 3, 1))).toBe("2026-27");
    expect(currentFinancialYear(new Date(2026, 2, 31))).toBe("2025-26");
  });

  test("financialYearOf uses the calendar month", () => {
    expect(financialYearOf(2027, 3)).toBe("2026-27");
    expect(financialYearOf(2026, 4)).toBe("2026-27");
  });

  test("quarters follow the Apr-Mar cycle", () => {
    expect(currentQuarter(new Date(2026, 3, 15))).toBe(1);
    expect(currentQuarter(new Date(2026, 6, 15))).toBe(2);
    expect(currentQuarter(new Date(2026, 9, 15))).toBe(3);
    expect(currentQuarter(new Date(2027, 0, 15))).toBe(4);
  });

  test("fyMonthIndex maps Apr to 1 and Mar to 12", () => {
    expect(fyMonthIndex(4)).toBe(1);
    expect(fyMonthIndex(12)).toBe(9);
    expect(fyMonthIndex(1)).toBe(10);
    expect(fyMonthIndex(3)).toBe(12);
  });

  test("fyStartYear rolls January-March back a year", () => {
    expect(fyStartYear(2026, 4)).toBe(2026);
    expect(fyStartYear(2026, 1)).toBe(2025);
  });

  test("fyMonthsBefore lists the elapsed months oldest first", () => {
    expect(fyMonthsBefore(2026, 7)).toEqual([
      { year: 2026, month: 4 },
      { year: 2026, month: 5 },
      { year: 2026, month: 6 },
    ]);
  });

  test("fyMonthsBefore crosses the calendar year for Jan-Mar", () => {
    expect(fyMonthsBefore(2026, 1)).toEqual([
      { year: 2025, month: 4 },
      { year: 2025, month: 5 },
      { year: 2025, month: 6 },
      { year: 2025, month: 7 },
      { year: 2025, month: 8 },
      { year: 2025, month: 9 },
      { year: 2025, month: 10 },
      { year: 2025, month: 11 },
      { year: 2025, month: 12 },
    ]);
  });

  test("remainingMonthsInFy includes the current month", () => {
    expect(remainingMonthsInFy(2026, 7)).toBe(9);
    expect(remainingMonthsInFy(2027, 3)).toBe(1);
  });

  test("an exit date inside the FY caps the projection", () => {
    expect(remainingMonthsInFy(2026, 7, "2026-09-30")).toBe(3);
    expect(remainingMonthsInFy(2026, 1, "2026-01-15")).toBe(1);
  });

  test("an exit date in another FY is ignored", () => {
    expect(remainingMonthsInFy(2026, 7, "2027-05-01")).toBe(9);
  });
});
