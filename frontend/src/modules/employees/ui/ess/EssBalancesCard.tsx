"use client";

// ESS — leave balances card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { EmptyState } from "@/components/shared/EmptyState";
import { leaveHex } from "@/modules/leave/ui/LeaveTypePill";
import { cn } from "@/shared/utils/cn";
import type { LeaveBalanceDTO } from "@/modules/leave/types";


export function BalancesCard({ balances, className }: { balances: LeaveBalanceDTO[]; className?: string }) {
  return (
    <Card className={cn("shadow-xs", className)}>
      <CardHeader className="pb-3">
        <CardTitle className="text-sm font-medium">Leave balances</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">Year {balances[0]?.year ?? new Date().getFullYear()}</p>
      </CardHeader>
      <CardContent className="space-y-4">
        {balances.length === 0 ? (
          <EmptyState title="No leave types configured for your workspace." className="py-6" />
        ) : (
          balances.map((b) => {
            const usedPct = b.entitled > 0 ? Math.min(100, (b.used / b.entitled) * 100) : 0;
            return (
              <div key={b.leaveTypeId}>
                <div className="flex items-center justify-between gap-2 text-sm">
                  <span className="truncate font-medium">{b.leaveTypeName}</span>
                  <span className="shrink-0 text-xs text-muted-foreground">available {b.available}</span>
                </div>
                <div
                  className="relative mt-1.5 h-2 overflow-hidden rounded-full bg-muted"
                  role="progressbar"
                  aria-label={`${b.leaveTypeName} used`}
                  aria-valuenow={b.used}
                  aria-valuemin={0}
                  aria-valuemax={b.entitled}
                >
                  <div
                    className="h-full rounded-full transition-[width] duration-200"
                    style={{ width: `${usedPct}%`, backgroundColor: leaveHex(b.colorKey) }}
                  />
                </div>
                <p className="mt-1 text-xs text-muted-foreground">
                  {b.used} used of {b.entitled}
                  {b.pending > 0 ? ` · ${b.pending} pending approval` : ""}
                </p>
              </div>
            );
          })
        )}
      </CardContent>
    </Card>
  );
}
