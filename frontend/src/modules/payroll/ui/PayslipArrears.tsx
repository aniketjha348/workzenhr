"use client";

// Payslip arrears breakup (Wave F5): the past-period deltas folded into a
// payout payslip by the arrears service. Component rows show one component's
// finalized -> revised change per past period; the __STATUTORY__ rows carry
// the statutory delta map as JSON (deltaGross/PF/ESI/PT/TDS/Net), aggregated
// here across periods. These amounts are ALREADY reflected in the payslip's
// earnings/deductions/net — this section is a breakup, never an addition.
import { useMemo } from "react";
import { inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import type { PayslipArrearsDTO } from "@/modules/payroll/types";

const STATUTORY_KEY = "__STATUTORY__";

/** Shared "Arrears" chip for payslip list/detail surfaces (Wave BK follow-up). */
export function ArrearsBadge() {
  return (
    <span className="rounded-full border border-warning/30 bg-warning-subtle px-2 py-0.5 text-xs font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
      Arrears
    </span>
  );
}

const COMPONENT_LABELS: Record<string, string> = {
  BASIC: "Basic",
  HRA: "House rent allowance",
  OTHER_ALLOWANCES: "Other allowances",
  VARIABLE_PAY: "Variable pay",
  PF: "Provident fund",
  ESI: "Employee state insurance",
  PT: "Professional tax",
  TDS: "TDS",
  LWF: "Labour Welfare Fund",
};

const STATUTORY_ROWS = [
  { key: "deltaGross", label: "Gross" },
  { key: "deltaPfEmployee", label: "Provident fund (employee)" },
  { key: "deltaEsiEmployee", label: "ESI (employee)" },
  { key: "deltaProfessionalTax", label: "Professional tax" },
  { key: "deltaTds", label: "TDS" },
  { key: "deltaNet", label: "Net pay" },
] as const;

/** Signed money: +₹4,400 / −₹600 / ₹0 (plain `inr` carries no sign). */
function signedInr(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) return "—";
  if (value > 0) return `+${inr(value)}`;
  if (value < 0) return `-${inr(-value)}`;
  return inr(0);
}

function componentLabel(key: string): string {
  const known = COMPONENT_LABELS[key.toUpperCase()];
  if (known) return known;
  return key
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

/** Parses one __STATUTORY__ row's delta map; null when absent/corrupt. */
function parseStatutoryDeltas(json: string | null | undefined): Record<string, number> | null {
  if (!json) return null;
  try {
    const parsed: unknown = JSON.parse(json);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) return null;
    const out: Record<string, number> = {};
    for (const [key, value] of Object.entries(parsed as Record<string, unknown>)) {
      const amount = typeof value === "number" ? value : Number(value);
      if (Number.isFinite(amount)) out[key] = amount;
    }
    return out;
  } catch {
    return null;
  }
}

export function PayslipArrearsBreakup({ arrears }: { arrears: PayslipArrearsDTO | null | undefined }) {
  const componentRows = useMemo(
    () => (arrears?.lines ?? []).filter((line) => line.componentKey !== STATUTORY_KEY),
    [arrears]
  );
  const statutoryTotals = useMemo(() => {
    const totals: Record<string, number> = {};
    let parsedAny = false;
    for (const line of arrears?.lines ?? []) {
      if (line.componentKey !== STATUTORY_KEY) continue;
      const deltas = parseStatutoryDeltas(line.statutoryDeltasJson);
      if (!deltas || Object.keys(deltas).length === 0) continue;
      parsedAny = true;
      for (const { key } of STATUTORY_ROWS) {
        totals[key] = (totals[key] ?? 0) + (deltas[key] ?? 0);
      }
    }
    return parsedAny ? totals : null;
  }, [arrears]);

  if (!arrears?.hasArrears || arrears.lines.length === 0) return null;

  return (
    <section className="mt-4 border-t pt-4">
      <div className="flex items-center justify-between gap-2">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Arrears breakup</p>
        <ArrearsBadge />
      </div>
      <p className="mt-1 text-xs text-muted-foreground">
        Past-period arrears already included in the earnings, deductions and net pay above — shown here for breakup only.
      </p>

      {componentRows.length > 0 && (
        <div className="mt-3">
          <p className="mb-1 text-xs font-semibold uppercase tracking-wide text-muted-foreground">Component changes by past period</p>
          <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b text-left text-xs text-muted-foreground">
                <th className="py-1.5 font-medium">Period</th>
                <th className="py-1.5 font-medium">Component</th>
                <th className="py-1.5 font-medium">Finalized → Revised</th>
                <th className="py-1.5 text-right font-medium">Arrears delta</th>
              </tr>
            </thead>
            <tbody>
              {componentRows.map((line) => (
                <tr key={line.id} className="border-b border-dashed last:border-0">
                  <td className="py-1.5 whitespace-nowrap">
                    {periodLabel(line.periodMonth, line.periodYear)}
                    {line.kind === "NEW_JOINEE" && (
                      <span className="block text-xs text-muted-foreground">New joinee arrears</span>
                    )}
                  </td>
                  <td className="py-1.5">{componentLabel(line.componentKey)}</td>
                  <td className="py-1.5 whitespace-nowrap tabular-nums">
                    {inr(line.finalizedAmount)} → {inr(line.revisedAmount)}
                  </td>
                  <td
                    className={`py-1.5 text-right font-medium tabular-nums ${
                      (line.deltaAmount ?? 0) > 0
                        ? "text-success dark:text-success"
                        : (line.deltaAmount ?? 0) < 0
                          ? "text-danger dark:text-danger"
                          : "text-muted-foreground"
                    }`}
                  >
                    {signedInr(line.deltaAmount)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          </div>
        </div>
      )}

      {statutoryTotals && (
        <div className="mt-3">
          <p className="mb-1 text-xs font-semibold uppercase tracking-wide text-muted-foreground">Statutory arrears</p>
          <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <tbody>
              {STATUTORY_ROWS.map(({ key, label }) => {
                const value = statutoryTotals[key] ?? 0;
                const isNet = key === "deltaNet";
                return (
                  <tr key={key} className={isNet ? "border-t" : undefined}>
                    <td className={`py-1.5 ${isNet ? "font-semibold" : "text-muted-foreground"}`}>
                      {isNet ? "Arrears — net pay" : label}
                    </td>
                    <td
                      className={`py-1.5 text-right tabular-nums ${
                        isNet
                          ? "font-semibold text-primary"
                          : value > 0
                            ? "text-success dark:text-success"
                            : value < 0
                              ? "text-danger dark:text-danger"
                              : "text-muted-foreground"
                      }`}
                    >
                      {signedInr(value)}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
          </div>
        </div>
      )}
    </section>
  );
}
