"use client";

// Attendance period-lock banner (issue #109): a finalized payroll run for a
// month in the visible window means attendance edits after cut-off are
// blocked. The backend lock is owned by payroll; this is the visible
// indicator plus the per-dialog block.

import { Lock } from "lucide-react";
import { useAttendancePeriodLocks } from "@/modules/attendance/services/att-queries";
import { periodLockMessage } from "@/modules/attendance/ui/attendance-insights";

export function PeriodLockBanner({ from, to }: { from: string; to: string }) {
  const { data } = useAttendancePeriodLocks(from, to);
  const locks = data?.locks ?? [];
  if (locks.length === 0) return null;
  return (
    <div
      role="status"
      className="flex flex-wrap items-start gap-2 rounded-lg border border-warning/40 bg-warning-subtle px-3 py-2 text-xs text-warning"
    >
      <Lock className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden="true" />
      <div className="min-w-0 space-y-0.5">
        {locks.map((lock) => (
          <p key={`${lock.periodYear}-${lock.periodMonth}-${lock.payGroupId ?? "all"}`}>
            {periodLockMessage(lock)}
          </p>
        ))}
      </div>
    </div>
  );
}
