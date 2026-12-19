"use client";

// WorkZen HR — Onboarding & Exit: full & final settlement preview dialog.
// Split from ExitsTab.tsx (behavior-preserving refactor).

import { useCallback, type ReactNode } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, RotateCcw } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ExitRecordDTO } from "@/modules/lifecycle/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Skeleton } from "@/components/ui/skeleton";
import { CategoryChip } from "./CategoryChip";
import { EXITS_URL, exitTypeLabel } from "./exit-constants";
import type { ExitDetailResponse } from "./exit-types";
import type { HrTaskV14 } from "./lifecycle-v14-types";

const TASKS_URL = "/api/v1/tenant/lifecycle/tasks";

function DetailRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-4 px-3 py-2">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="text-right font-medium tabular-nums">{value}</dd>
    </div>
  );
}

export function SettlementPreviewDialog({
  exit,
  open,
  onOpenChange,
  onSettle,
}: {
  exit: ExitRecordDTO | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onSettle: (exit: ExitRecordDTO) => void;
}) {
  const qc = useQueryClient();
  const exitId = exit?.id ?? null;
  const detail = useQuery({
    queryKey: ["lifecycle", "exits", "detail", exitId],
    queryFn: async () => {
      if (!exitId) throw new Error("No exit selected.");
      return api.get<ExitDetailResponse>(`${EXITS_URL}/${exitId}`);
    },
    enabled: open && Boolean(exitId),
  });
  const toggleTask = useMutation({
    mutationFn: ({ id, status }: { id: string; status: "PENDING" | "DONE" }) =>
      api.patch(`${TASKS_URL}/${id}`, { status }),
    onSuccess: (_d, vars) => {
      toast.success(vars.status === "DONE" ? "Exit task marked done." : "Exit task reopened.");
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });
  const refetchDetail = detail.refetch;
  const handleRetry = useCallback(() => {
    void refetchDetail();
  }, [refetchDetail]);

  const canSettle = exit?.status === "INITIATED" || exit?.status === "IN_PROGRESS";
  const d = detail.data;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Full & final settlement</DialogTitle>
          <DialogDescription>
            {exit ? `${exit.employeeName} · ${exitTypeLabel(exit.type)} · last working day ${fmtDate(exit.lastWorkingDate)}` : ""}
          </DialogDescription>
        </DialogHeader>
        {detail.isLoading ? (
          <div className="space-y-3">
            {Array.from({ length: 6 }).map((_, i) => (
              <Skeleton key={i} className="h-5 w-full" />
            ))}
          </div>
        ) : detail.isError ? (
          <InlineErrorMessage message={detail.error.message} error={detail.error} onRetry={handleRetry} />
        ) : d ? (
          <div className="space-y-4">
            {d.tasks.length === 0 ? (
              <p className="text-sm text-muted-foreground">No checklist tasks (no active EXIT templates)</p>
            ) : (
              <div>
                <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
                  Offboarding checklist ({d.tasks.filter((t) => t.status === "DONE").length}/{d.tasks.length} done)
                </p>
                <ul className="mt-2 space-y-1.5">
                  {d.tasks.map((t) => {
                    const v14 = t as HrTaskV14;
                    const done = t.status === "DONE";
                    const busy = toggleTask.isPending && toggleTask.variables?.id === t.id;
                    return (
                      <li key={t.id} className="flex flex-wrap items-center justify-between gap-2 text-sm">
                        <span className={cn("min-w-0 flex-1 truncate", done && "text-muted-foreground line-through")}>
                          {t.title}
                        </span>
                        <span className="flex shrink-0 items-center gap-1.5">
                          <CategoryChip category={t.category} />
                          {v14.mandatory && (
                            <span className="inline-flex items-center rounded-md border border-warning/30 bg-warning-subtle px-1.5 py-0.5 text-xs font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
                              Mandatory
                            </span>
                          )}
                          <StatusBadge value={t.status} />
                          {canSettle && (
                            <Button
                              variant="outline"
                              size="sm"
                              disabled={busy}
                              onClick={() => toggleTask.mutate({ id: t.id, status: done ? "PENDING" : "DONE" })}
                            >
                              {done ? (
                                <>
                                  <RotateCcw className="mr-1 h-3 w-3" /> Reopen
                                </>
                              ) : (
                                <>
                                  <Check className="mr-1 h-3 w-3" /> Done
                                </>
                              )}
                            </Button>
                          )}
                        </span>
                      </li>
                    );
                  })}
                </ul>
              </div>
            )}
            <div className="divide-y rounded-lg border text-sm">
              <DetailRow label="Monthly salary base" value={inr(d.preview.salaryBase)} />
              <DetailRow label="Earned till LWD (pro-rated)" value={inr(d.preview.earnedTillLwd)} />
              <DetailRow
                label={`Leave encashment (${d.preview.encashedDays} ${d.preview.encashedDays === 1 ? "day" : "days"})`}
                value={inr(d.preview.leaveEncashment)}
              />
              <DetailRow label="Other credits" value={inr(d.preview.otherCredits)} />
              <DetailRow label="Recoveries (deducted)" value={inr(d.preview.recoveries)} />
              <DetailRow label="Statutory deductions" value={inr(d.preview.statutoryDeductions)} />
            </div>
            {d.preview.unreturnedAssetCount > 0 && (
              <p className="rounded-md border border-warning/30 bg-warning-subtle px-3 py-2 text-sm text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
                {d.preview.unreturnedAssetCount} company asset
                {d.preview.unreturnedAssetCount === 1 ? "" : "s"} still unreturned — collect before settling.
              </p>
            )}
            <div className="flex items-center justify-between rounded-lg border bg-muted/30 px-3 py-2.5">
              <span className="text-sm font-medium">Net payable</span>
              <span className="text-lg font-semibold tabular-nums text-success dark:text-success">
                {inr(d.preview.netPayable)}
              </span>
            </div>
          </div>
        ) : null}
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Close
          </Button>
          {canSettle && <MutButton onClick={() => exit && onSettle(exit)}>Settle & close</MutButton>}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
