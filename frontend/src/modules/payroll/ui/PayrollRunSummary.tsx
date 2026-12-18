"use client";

// Payroll run detail - summary card, stepper and totals. Split from
// PayrollRuns.tsx (behavior-preserving).
import { Banknote, CheckCircle2, FileText, Lock, RotateCcw, Send } from "lucide-react";
import { PAYROLL_RUN_TYPE_LABELS, type PayrollRunDTO } from "@/modules/payroll/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { StatCard } from "@/components/shared/StatCard";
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

export function PayrollRunSummary({ run, stepIndex, payGroupName }: { run: PayrollRunDTO; stepIndex: number; payGroupName?: string | null }) {
  return (
    <>
      <div className="rounded-2xl border bg-card p-5 shadow-xs">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-lg font-semibold">{periodLabel(run.periodMonth, run.periodYear)} payroll</h2>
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
          {STEPS.map((step, i) => {
            const done = i <= stepIndex;
            return (
              <div key={step.key} className={cn("flex items-center", i < STEPS.length - 1 && "flex-1")} aria-current={i === stepIndex ? "step" : undefined}>
                <div className="flex flex-col items-center gap-1">
                  <span
                    className={cn(
                      "flex h-8 w-8 items-center justify-center rounded-full border",
                      done ? "border-primary bg-primary text-primary-foreground" : "border-border bg-muted/40 text-muted-foreground"
                    )}
                  >
                    <step.icon className="h-4 w-4" aria-hidden="true" />
                  </span>
                  <span className={cn("text-xs font-medium", done ? "text-foreground" : "text-muted-foreground")}>{step.label}</span>
                </div>
                {i < STEPS.length - 1 && <div className={cn("mx-2 mb-5 h-0.5 flex-1", i < stepIndex ? "bg-primary" : "bg-border")} />}
              </div>
            );
          })}
        </div></div>
      </div>

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard label="Gross" value={inr(run.totalGross)} hint="Total earnings" />
        <StatCard label="Deductions" value={inr(run.totalDeductions)} hint="PF, ESI, TDS, PT" />
        <StatCard label="Net" value={inr(run.totalNet)} hint="Take-home total" />
        <StatCard label="Employer cost" value={inr(run.employerCost)} hint="incl. employer PF/ESI" />
      </div>
    </>
  );
}
