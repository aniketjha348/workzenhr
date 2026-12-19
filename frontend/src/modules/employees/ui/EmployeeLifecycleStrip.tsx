"use client";

// Employee detail header — employment lifecycle strip (issue #108).
//
// Honest scope: the employee record models PROBATION / ACTIVE /
// NOTICE_PERIOD / EXITED plus confirmedAt, so the strip shows exactly those
// stages. Draft / invited / onboarding are onboarding-module states that do
// not exist on this record and are not faked here; the actions for each state
// stay in the page header Status menu (activate, record exit, reinstate) and
// the lifecycle module's probation confirmation.

import { Check } from "lucide-react";
import { cn } from "@/shared/utils/cn";
import { fmtDate } from "@/shared/utils/format";
import type { EmployeeDTO } from "@/modules/employees/types";

interface Stage {
  key: string;
  label: string;
}

const STAGES: Stage[] = [
  { key: "joined", label: "Joined" },
  { key: "probation", label: "Probation" },
  { key: "active", label: "Active" },
  { key: "confirmed", label: "Confirmed" },
  { key: "notice", label: "Notice" },
  { key: "exited", label: "Exited" },
];

/** Index of the stage the employee is currently in (0-based). */
export function lifecycleStageIndex(employee: Pick<EmployeeDTO, "employmentStatus" | "confirmedAt">): number {
  switch (employee.employmentStatus) {
    case "EXITED":
      return STAGES.length - 1;
    case "NOTICE_PERIOD":
      return 4;
    case "PROBATION":
      return 1;
    case "ACTIVE":
      return employee.confirmedAt ? 3 : 2;
    default:
      return 2;
  }
}

export function EmployeeLifecycleStrip({ employee }: { employee: EmployeeDTO }) {
  const current = lifecycleStageIndex(employee);
  const hint =
    employee.employmentStatus === "EXITED"
      ? `Exited${employee.exitDate ? ` on ${fmtDate(employee.exitDate)}` : ""}`
      : employee.employmentStatus === "NOTICE_PERIOD"
        ? "Serving the notice period"
        : employee.employmentStatus === "PROBATION"
          ? `On probation${employee.probationMonths ? ` · ${employee.probationMonths} month${employee.probationMonths === 1 ? "" : "s"}` : ""}`
          : employee.confirmedAt
            ? `Confirmed on ${fmtDate(employee.confirmedAt)}`
            : "Active — not yet confirmed";

  return (
    <div className="space-y-1.5">
      <ol className="flex flex-wrap items-center gap-x-1 gap-y-1 text-xs" aria-label="Employment lifecycle">
        {STAGES.map((stage, index) => {
          const state = index < current ? "done" : index === current ? "current" : "upcoming";
          return (
            <li key={stage.key} className="flex items-center gap-1">
              {index > 0 && <span aria-hidden="true" className="h-px w-3 bg-border" />}
              <span
                aria-current={state === "current" ? "step" : undefined}
                className={cn(
                  "inline-flex items-center gap-1 rounded-full border px-2 py-0.5",
                  state === "done" && "border-emerald-600/30 bg-emerald-50 text-emerald-700 dark:bg-emerald-950/40 dark:text-emerald-400",
                  state === "current" && "border-primary/40 bg-primary/10 font-medium text-primary",
                  state === "upcoming" && "text-muted-foreground"
                )}
              >
                {state === "done" && <Check className="h-3 w-3" aria-hidden="true" />}
                {stage.label}
              </span>
            </li>
          );
        })}
      </ol>
      <p className="text-xs text-muted-foreground">{hint}</p>
    </div>
  );
}
