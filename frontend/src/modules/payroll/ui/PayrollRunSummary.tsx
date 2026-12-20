"use client";

// Payroll run detail - summary card, stepper and totals. Split from
// PayrollRuns.tsx (behavior-preserving).
import { Banknote, Building2, CheckCircle2, FileText, Lock, Receipt, RotateCcw, Send, Wallet, XCircle } from "lucide-react";
import { PAYROLL_RUN_TYPE_LABELS, type PayrollRunDTO } from "@/modules/payroll/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { StatsCard } from "@/components/shared/StatsCard";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/shared/utils/cn";

export const STEPS = [
  { key: "DRAFT", label: "Draft", icon: FileText },
  { key: "PENDING_APPROVAL", label: "Submitted", icon: Send },
  { key: "APPROVED", label: "Approved", icon: CheckCircle2 },
  { key: "PAID", label: "Paid", icon: Banknote },
  { key: "LOCKED", label: "Locked", icon: Lock },
];

/** Terminal off-path statuses: shown as a terminal step instead of the stepper position. */
export const REVERSED_STEP = { key: "REVERSED", label: "Reversed", icon: RotateCcw };
export const CANCELLED_STEP = { key: "CANCELLED", label: "Cancelled", icon: XCircle };

export function PayrollRunSummary({ run, stepIndex, payGroupName }: { run: PayrollRunDTO; stepIndex: number; payGroupName?: string | null }) {
  const normalizedStatus = (run.status ?? "").toUpperCase();
  const terminalStep =
    normalizedStatus === "REVERSED"
      ? REVERSED_STEP
      : normalizedStatus === "CANCELLED"
        ? CANCELLED_STEP
        : null;
  const displaySteps = terminalStep ? [...STEPS, terminalStep] : STEPS;
  const activeIndex = terminalStep ? displaySteps.length - 1 : stepIndex;
  return (
    <>
      <div className="rounded-lg border bg-card p-5 shadow-card">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="font-display text-lg font-semibold tracking-tight">{periodLabel(run.periodMonth, run.periodYear)} payroll</h2>
          <div className="flex flex-wrap items-center gap-2">
            {run.runType && <Badge variant="outline">{PAYROLL_RUN_TYPE_LABELS[run.runType] ?? run.runType}</Badge>}
            {payGroupName && <Badge variant="secondary">{payGroupName}</Badge>}
            <StatusBadge value={run.status} />
          </div>
        </div>
        <p className="mt-1 text-xs text-muted-foreground">
          {run.workingDays} working days · {run.employeeCount} employees
          {run.processedBy && <> · processed by {run.processedBy}</>}
          {run.approvedBy && <> · approved by {run.approvedBy}</>}
          {run.paidAt && <> · paid {fmtDate(run.paidAt)}</>}
          {run.lockedAt && <> · locked {fmtDate(run.lockedAt)}</>}
          {run.reversedAt && <> · reversed {fmtDate(run.reversedAt)}{run.reversalReason ? ` (${run.reversalReason})` : ""}</>}
        </p>

        {/* Stepper */}
        <div className="mt-5 overflow-x-auto pb-1" aria-label="Payroll run progress"><div className="flex min-w-[560px] items-center">
          {displaySteps.map((step, i) => {
            const isTerminal = terminalStep !== null && i === activeIndex;
            const done = isTerminal ? false : i <= activeIndex;
            const isCurrent = i === activeIndex;
            return (
              <div key={step.key} className={cn("flex items-center", i < displaySteps.length - 1 && "flex-1")} aria-current={isCurrent ? "step" : undefined}>
                <div className="flex flex-col items-center gap-1.5">
                  <span
                    className={cn(
                      "flex h-8 w-8 items-center justify-center rounded-full border transition-colors duration-(--motion-duration-fast)",
                      isTerminal
                        ? "border-danger bg-danger-subtle text-danger ring-4 ring-danger/15"
                        : done
                          ? cn("border-primary bg-primary text-primary-foreground", isCurrent && "ring-4 ring-primary/15")
                          : "border-border bg-muted/40 text-muted-foreground"
                    )}
                  >
                    <step.icon className="h-4 w-4" aria-hidden="true" />
                  </span>
                  <span className={cn("text-xs", isCurrent ? "font-semibold" : "font-medium", isTerminal ? "text-danger" : done ? "text-foreground" : "text-muted-foreground")}>{step.label}</span>
                </div>
                {i < displaySteps.length - 1 && <div className={cn("mx-2 mb-5 h-0.5 flex-1 rounded-full transition-colors duration-(--motion-duration-fast)", i < activeIndex && !terminalStep ? "bg-primary" : "bg-border")} />}
              </div>
            );
          })}
        </div></div>
      </div>

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <StatsCard title="Gross" value={inr(run.totalGross)} hint="Total earnings" icon={<Banknote className="h-5 w-5" />} variant="primary" />
        <StatsCard title="Deductions" value={inr(run.totalDeductions)} hint="PF, ESI, TDS, PT" icon={<Receipt className="h-5 w-5" />} variant="warning" />
        <StatsCard title="Net" value={inr(run.totalNet)} hint="Take-home total" icon={<Wallet className="h-5 w-5" />} variant={run.totalNet < 0 ? "error" : "success"} />
        <StatsCard title="Employer cost" value={inr(run.employerCost)} hint="incl. employer PF/ESI" icon={<Building2 className="h-5 w-5" />} />
      </div>
    </>
  );
}
