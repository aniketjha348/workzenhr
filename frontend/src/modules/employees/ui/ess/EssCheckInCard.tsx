"use client";

// ESS — today-at-work check-in/out card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useEffect, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { LogIn, LogOut } from "lucide-react";
import { toast } from "sonner";
import { MutButton } from "@/components/shared/MutButton";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { api } from "@/shared/middleware/client-api.client";
import { isNetworkError } from "@/shared/utils/error-copy";
import { fmtDate, fmtMinutes, fmtTime, todayStr } from "@/shared/utils/format";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";


export function CheckInCard({ record }: { record: AttendanceRecordDTO | null }) {
  // spans 3/5 of the row when the leave balances card sits beside it
  const qc = useQueryClient();
  const [now, setNow] = useState(() => Date.now());
  const [confirmCheckoutOpen, setConfirmCheckoutOpen] = useState(false);
  const live = Boolean(record?.checkIn && !record?.checkOut);

  useEffect(() => {
    if (!live) return;
    // The card displays elapsed MINUTES — a 1s interval re-rendered the
    // whole subtree 60x more often than the display can change.
    const timer = window.setInterval(() => setNow(Date.now()), 15_000);
    return () => window.clearInterval(timer);
  }, [live]);

  const mutation = useMutation({
    mutationFn: (action: "check-in" | "check-out") => api.post(`/api/v1/tenant/attendance/${action}`),
    onSuccess: () => {
      toast.success("Recorded");
      void qc.invalidateQueries({ queryKey: ["tenant", "ess"] });
    },
    onError: (err: Error) =>
      toast.error(
        isNetworkError(err)
          ? "Couldn't reach the server — check your connection and try again."
          : err.message,
      ),
  });

  const elapsedMinutes = record?.checkIn
    ? Math.max(0, Math.floor((now - new Date(record.checkIn).getTime()) / 60000))
    : 0;

  return (
    <Card className="h-full">
      <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
        <div>
          <CardTitle as="h2" className="text-sm font-semibold">Today at work</CardTitle>
          <p className="mt-1 text-xs text-muted-foreground">{fmtDate(todayStr())}</p>
        </div>
        {record && <StatusBadge value={record.status} />}
      </CardHeader>
      <CardContent>
        {!record ? (
          <div className="flex flex-col items-start gap-3">
            <p className="text-sm text-muted-foreground">No check-in recorded today.</p>
            <MutButton size="lg" className="h-11 px-6 text-sm" loading={mutation.isPending} onClick={() => mutation.mutate("check-in")}>
              <LogIn className="mr-2 h-4 w-4" aria-hidden="true" /> Check in
            </MutButton>
          </div>
        ) : record.checkIn && !record.checkOut ? (
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div>
              <p className="text-xs text-muted-foreground">Checked in at {fmtTime(record.checkIn)} · working</p>
              <p className="mt-1 text-3xl font-semibold tabular-nums tracking-tight">{fmtMinutes(elapsedMinutes)}</p>
            </div>
            <MutButton size="lg" variant="outline" className="h-11 px-6 text-sm" loading={mutation.isPending} onClick={() => setConfirmCheckoutOpen(true)}>
              <LogOut className="mr-2 h-4 w-4" aria-hidden="true" /> Check out
            </MutButton>
          </div>
        ) : (
          <div className="flex flex-wrap items-center gap-x-6 gap-y-3">
            <div className="rounded-lg border bg-muted/40 px-4 py-2.5">
              <p className="text-xs text-muted-foreground">Worked today</p>
              <p className="text-xl font-semibold tabular-nums">{fmtMinutes(record.workedMinutes)}</p>
            </div>
            <div className="text-sm text-muted-foreground">
              <p>In {fmtTime(record.checkIn)}</p>
              <p>Out {fmtTime(record.checkOut)}</p>
            </div>
            <div className="flex flex-col gap-1 text-xs">
              {record.lateMinutes > 0 && <span className="rounded-full bg-warning-subtle px-2 py-0.5 font-medium text-warning-foreground dark:text-warning">Late by {record.lateMinutes}m</span>}
              {record.overtimeMinutes > 0 && <span className="rounded-full bg-success-subtle px-2 py-0.5 font-medium text-success">Overtime {record.overtimeMinutes}m</span>}
            </div>
          </div>
        )}
        {mutation.isError && (
          <div
            role="alert"
            className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-lg border border-destructive/30 bg-destructive/5 px-3 py-2 text-xs text-foreground"
          >
            <span>
              {isNetworkError(mutation.error)
                ? "Couldn't reach the server — check your connection and tap retry."
                : mutation.error instanceof Error
                  ? mutation.error.message
                  : "Couldn't record attendance."}
            </span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="h-8"
              disabled={mutation.isPending}
              onClick={() => mutation.mutate(mutation.variables ?? "check-in")}
            >
              Try again
            </Button>
          </div>
        )}
      </CardContent>
      <ConfirmDialog
        open={confirmCheckoutOpen}
        onOpenChange={setConfirmCheckoutOpen}
        title="Check out now?"
        description={
          record?.checkIn
            ? `You've worked ${fmtMinutes(elapsedMinutes)} since checking in at ${fmtTime(record.checkIn)}. Check out only when you're done for the day.`
            : "Record your check-out for today?"
        }
        confirmLabel="Check out"
        onConfirm={async () => {
          try {
            await mutation.mutateAsync("check-out");
          } catch {
            // mutation.onError surfaces the server message via toast.
          }
        }}
      />
    </Card>
  );
}
