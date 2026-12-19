import { describe, expect, it } from "bun:test";
import type { ExpensePolicyCheckDTO, ExpensePolicyDTO } from "@/modules/expenses/types";
import {
  evaluateExpensePolicy,
  isOverPolicyLimit,
  isPayrollMonth,
  payrollMonthOptions,
  policyForCategory,
  receiptRequiredFor,
} from "./expense-policy";

const check = (over: Partial<ExpensePolicyCheckDTO>): ExpensePolicyCheckDTO => ({
  category: "FOOD",
  amount: 250,
  monthlyLimit: 200,
  monthlySpent: 0,
  annualLimit: null,
  annualSpent: 0,
  receiptRequired: false,
  ...over,
});

describe("evaluateExpensePolicy", () => {
  it("warns when the amount alone exceeds the monthly limit", () => {
    const warnings = evaluateExpensePolicy(check({}));
    expect(warnings).toHaveLength(1);
    expect(warnings[0].kind).toBe("monthly");
    expect(warnings[0].message).toContain("₹250.00");
    expect(warnings[0].message).toContain("₹200.00");
    expect(warnings[0].message).not.toContain("already claimed");
  });

  it("counts already-committed spend against the limit", () => {
    const warnings = evaluateExpensePolicy(check({ amount: 50, monthlySpent: 180 }));
    expect(warnings).toHaveLength(1);
    expect(warnings[0].message).toContain("already claimed this month");
  });

  it("does not warn at exactly the limit", () => {
    expect(evaluateExpensePolicy(check({ amount: 50, monthlySpent: 150 }))).toEqual([]);
  });

  it("evaluates the annual limit independently", () => {
    const warnings = evaluateExpensePolicy(
      check({ amount: 100, monthlyLimit: null, annualLimit: 500, annualSpent: 450 })
    );
    expect(warnings.map((w) => w.kind)).toEqual(["annual"]);
    expect(warnings[0].message).toContain("already claimed this year");
  });

  it("returns nothing without a policy row and stays false for uncapped checks", () => {
    expect(evaluateExpensePolicy(null)).toEqual([]);
    expect(evaluateExpensePolicy(undefined)).toEqual([]);
    expect(isOverPolicyLimit(check({ monthlyLimit: null }))).toBe(false);
    expect(isOverPolicyLimit(check({}))).toBe(true);
  });

  it("surfaces the receipt-mandatory rule", () => {
    expect(receiptRequiredFor(check({ receiptRequired: true }))).toBe(true);
    expect(receiptRequiredFor(check({}))).toBe(false);
    expect(receiptRequiredFor(null)).toBe(false);
  });
});

describe("policyForCategory", () => {
  const rows: ExpensePolicyDTO[] = [
    { category: "FOOD", monthlyLimit: 200, annualLimit: null, receiptRequired: true, configured: true },
    { category: "TRAVEL", monthlyLimit: null, annualLimit: null, receiptRequired: false, configured: false },
  ];
  it("finds the stored row for a category", () => {
    expect(policyForCategory(rows, "FOOD")?.monthlyLimit).toBe(200);
    expect(policyForCategory(rows, "TRAVEL")?.configured).toBe(false);
    expect(policyForCategory(rows, "TEAM")).toBeUndefined();
    expect(policyForCategory(undefined, "FOOD")).toBeUndefined();
  });
});

describe("payroll month helpers", () => {
  it("lists the current month first and rolls over the year", () => {
    const options = payrollMonthOptions(new Date(2026, 10, 15), 3);
    expect(options.map((o) => o.value)).toEqual(["2026-11", "2026-12", "2027-01"]);
    expect(options[0].label).toContain("November");
    expect(options[0].label).toContain("2026");
  });

  it("validates YYYY-MM shape and range", () => {
    expect(isPayrollMonth("2027-01")).toBe(true);
    expect(isPayrollMonth("2027-13")).toBe(false);
    expect(isPayrollMonth("2027-1")).toBe(false);
    expect(isPayrollMonth(null)).toBe(false);
  });
});
