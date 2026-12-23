// Expenses module -- policy evaluation helpers (issue #115).
//
// Pure and client-safe: the backend returns the raw limits/spend
// (`ExpensePolicyCheckDTO`) and the wizard turns them into the inline
// "exceeds the monthly limit" warning. Over-limit claims are warned at
// entry, never rejected at approval; only the receipt-mandatory rule is
// enforced server-side on submit.
import type { ExpensePolicyCheckDTO, ExpensePolicyDTO } from "@/modules/expenses/types";
import { inr } from "@/shared/utils/format";

export type PolicyWarningKind = "monthly" | "annual";

export interface PolicyWarning {
  kind: PolicyWarningKind;
  /** Human message rendered inline in the claim wizard. */
  message: string;
}

/** Stored policy for one category, or undefined when the tenant has none. */
export function policyForCategory(
  rows: ExpensePolicyDTO[] | undefined,
  category: string
): ExpensePolicyDTO | undefined {
  return rows?.find((row) => row.category === category);
}

/**
 * Warnings for a prospective claim: a limit is exceeded when the amount plus
 * the already-committed spend for the period is above it. Exact (never
 * rounded) comparisons on the numbers the server sent.
 */
export function evaluateExpensePolicy(check: ExpensePolicyCheckDTO | null | undefined): PolicyWarning[] {
  if (!check) return [];
  const warnings: PolicyWarning[] = [];
  const amount = check.amount ?? 0;
  const monthlySpent = check.monthlySpent ?? 0;
  const annualSpent = check.annualSpent ?? 0;

  if (check.monthlyLimit !== null && check.monthlyLimit !== undefined
      && monthlySpent + amount > check.monthlyLimit) {
    warnings.push({
      kind: "monthly",
      message: `${inr(amount, { decimals: 2 })} exceeds the monthly ${inr(check.monthlyLimit, { decimals: 2 })} limit for this category`
        + (monthlySpent > 0 ? ` (${inr(monthlySpent, { decimals: 2 })} already claimed this month).` : "."),
    });
  }
  if (check.annualLimit !== null && check.annualLimit !== undefined
      && annualSpent + amount > check.annualLimit) {
    warnings.push({
      kind: "annual",
      message: `${inr(amount, { decimals: 2 })} exceeds the annual ${inr(check.annualLimit, { decimals: 2 })} limit for this category`
        + (annualSpent > 0 ? ` (${inr(annualSpent, { decimals: 2 })} already claimed this year).` : "."),
    });
  }
  return warnings;
}

/** True when the claim would cross either configured limit. */
export function isOverPolicyLimit(check: ExpensePolicyCheckDTO | null | undefined): boolean {
  return evaluateExpensePolicy(check).length > 0;
}

/** True when the category makes a receipt mandatory before submission. */
export function receiptRequiredFor(check: ExpensePolicyCheckDTO | null | undefined): boolean {
  return Boolean(check?.receiptRequired);
}
