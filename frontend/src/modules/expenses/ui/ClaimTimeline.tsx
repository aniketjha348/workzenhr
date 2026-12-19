"use client";

// Expenses -- claim status timeline (issue #115).
//
// Full stepper for the claim card/detail dialog and a one-line stage badge for
// the table row. Levels inside the approval stage are rendered separately by
// ApprovalProgress; this component owns the submitted -> approved -> finance
// -> paid lifecycle.
import { Check, Clock, X } from "lucide-react";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import { claimStage, claimTimeline, type TimelineState } from "@/modules/expenses/services/expense-timeline";
import { fmtDateTime } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";

const DOT_CLASS: Record<TimelineState, string> = {
  done: "bg-success text-success-foreground",
  current: "border-[1.5px] border-warning text-warning",
  upcoming: "border border-border text-muted-foreground",
  rejected: "bg-danger text-danger-foreground",
};

export function ClaimTimeline({ claim, className }: { claim: ExpenseClaimDTO; className?: string }) {
  const steps = claimTimeline(claim);
  return (
    <div className={cn("rounded-lg border bg-muted/30 p-3", className)}>
      <p className="mb-2.5 text-xs font-medium uppercase tracking-wide text-muted-foreground">
        Claim timeline
      </p>
      <ol aria-label="Claim status timeline">
        {steps.map((step, index) => {
          const last = index === steps.length - 1;
          const Icon = step.state === "done" ? Check : step.state === "rejected" ? X : Clock;
          return (
            <li key={step.key} className="relative flex gap-2.5 pb-3 last:pb-0" aria-current={step.state === "current" ? "step" : undefined}>
              {!last && (
                <span
                  aria-hidden="true"
                  className={cn(
                    "absolute left-[7px] top-4 h-[calc(100%-10px)] w-px",
                    step.state === "done" ? "bg-success/40" : "bg-border"
                  )}
                />
              )}
              <span
                aria-hidden="true"
                className={cn(
                  "relative z-10 mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-full",
                  DOT_CLASS[step.state]
                )}
              >
                {step.state === "current" ? (
                  <span className="h-1.5 w-1.5 rounded-full bg-current" />
                ) : (
                  <Icon className="h-2.5 w-2.5" />
                )}
              </span>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-baseline justify-between gap-x-2 text-xs">
                  <span className={cn("font-medium", step.state === "upcoming" ? "text-muted-foreground" : "text-foreground")}>
                    {step.label}
                  </span>
                  {step.at && <span className="shrink-0 text-2xs text-muted-foreground">{fmtDateTime(step.at)}</span>}
                </div>
                {step.detail && <p className="mt-0.5 text-2xs text-muted-foreground">{step.detail}</p>}
              </div>
            </li>
          );
        })}
      </ol>
    </div>
  );
}

/** Compact stage summary rendered inside the claim row's status cell. */
export function ClaimStageBadge({ claim }: { claim: ExpenseClaimDTO }) {
  const stage = claimStage(claim);
  return (
    <span
      className={cn(
        "inline-flex items-center gap-1 text-2xs",
        stage.state === "rejected" ? "text-danger" : stage.state === "done" ? "text-success" : "text-muted-foreground"
      )}
    >
      <span
        aria-hidden="true"
        className={cn(
          "h-1.5 w-1.5 rounded-full",
          stage.state === "rejected" ? "bg-danger" : stage.state === "done" ? "bg-success" : "bg-warning"
        )}
      />
      {stage.label}
    </span>
  );
}
