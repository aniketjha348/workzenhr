"use client";

// WorkZen HR — Onboarding & Exit: in-progress exit card. Split from
// ExitsTab.tsx (behavior-preserving refactor).

import { Calculator } from "lucide-react";
import type { ExitRecordDTO } from "@/modules/lifecycle/types";
import { fmtDate } from "@/shared/utils/format";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { exitTypeLabel } from "./exit-constants";

export function ExitCard({
  exit,
  onPreview,
  onSettle,
  onCancel,
}: {
  exit: ExitRecordDTO;
  onPreview: () => void;
  onSettle: () => void;
  onCancel: () => void;
}) {
  const total = exit.taskCounts?.total ?? 0;
  const done = exit.taskCounts?.done ?? 0;
  const pct = total > 0 ? Math.round((done / total) * 100) : 0;

  return (
    <div className="rounded-lg border bg-card p-4 shadow-xs">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex items-center gap-3">
          <UserAvatar name={exit.employeeName} />
          <div>
            <p className="text-sm font-medium">
              {exit.employeeName} <span className="font-normal text-muted-foreground">· {exit.employeeCode}</span>
            </p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              {exitTypeLabel(exit.type)} · notice {fmtDate(exit.noticeDate)} · last working day{" "}
              {fmtDate(exit.lastWorkingDate)}
            </p>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button size="sm" variant="outline" onClick={onPreview}>
            <Calculator className="mr-1 h-3.5 w-3.5" /> Settlement
          </Button>
          <Button
            size="sm"
            variant="outline"
            className="text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
            onClick={onCancel}
          >
            Cancel exit
          </Button>
          <Button size="sm" onClick={onSettle}>
            Settle & close
          </Button>
        </div>
      </div>
      <p className="mt-2.5 text-sm text-muted-foreground">
        <span className="font-medium text-foreground">Reason:</span> {exit.reason}
      </p>
      <div className="mt-3 flex flex-wrap items-center gap-3 border-t pt-3 text-xs text-muted-foreground">
        {total > 0 ? (
          <button
            type="button"
            onClick={onPreview}
            className="flex items-center gap-2 rounded-md outline-none hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
          >
            <div
              className="h-1.5 w-32 overflow-hidden rounded-full bg-muted"
              role="progressbar"
              aria-valuenow={pct}
              aria-valuemin={0}
              aria-valuemax={100}
              aria-label={`Exit checklist: ${done} of ${total} done`}
            >
              <div
                className="h-full rounded-full bg-success dark:bg-success"
                style={{ width: `${pct}%` }}
              />
            </div>
            <span className="tabular-nums underline decoration-dotted underline-offset-2">
              Checklist {done}/{total} done
            </span>
          </button>
        ) : (
          <span>No checklist tasks (no active EXIT templates)</span>
        )}
        <span>
          Initiated {fmtDate(exit.initiatedAt)} by {exit.initiatedBy}
        </span>
      </div>
    </div>
  );
}
