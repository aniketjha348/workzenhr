"use client";

// ESS — leave balances card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { EmptyState } from "@/components/shared/EmptyState";
import { Link } from "@/components/layout/router.client";
import { CalendarPlus } from "lucide-react";
import { leaveHex } from "@/modules/leave/ui/LeaveTypePill";
import { cn } from "@/shared/utils/cn";
import type { LeaveBalanceDTO } from "@/modules/leave/types";


export function BalancesCard({ balances, className, canApply = false }: { balances: LeaveBalanceDTO[]; className?: string; canApply?: boolean }) {
  return (
    <Card className={cn("shadow-card", className)}>
      <CardHeader className="pb-3">
        <CardTitle as="h3" className="text-sm font-semibold">Leave balances</CardTitle>
        <p className="mt-1 text-xs tabular-nums text-muted-foreground">Year {balances[0]?.year ?? new Date().getFullYear()}</p>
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
                  <span className="flex shrink-0 items-center gap-2 text-xs text-muted-foreground">
                    <span className="tabular-nums">
                      available <span className="font-semibold text-foreground">{b.available}</span>
                    </span>
                    {/* Inline apply (#110): the balance card is no longer
                        read-only - it deep-links into the Leave page with the
                        type preselected, so the ESS journey needs no re-entry.
                        Rendered only for callers holding leave:request. */}
                    {canApply && (
                      <Link
                        to={`/app/leave?action=new&type=${encodeURIComponent(b.leaveTypeId)}`}
                        className="inline-flex items-center gap-1 rounded-md bg-primary/10 px-2 py-0.5 text-2xs font-medium text-primary-strong transition-colors duration-(--motion-duration-fast) hover:bg-primary/15 focus-visible:outline-2 focus-visible:outline-offset-2"
                        aria-label={`Apply for ${b.leaveTypeName} leave`}
                      >
                        <CalendarPlus className="h-3 w-3" aria-hidden="true" />
                        Apply
                      </Link>
                    )}
                  </span>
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
                    className="h-full w-full origin-left rounded-full transition-transform duration-(--motion-duration-standard) ease-(--motion-ease-standard) motion-reduce:transition-none"
                    style={{ transform: `scaleX(${usedPct / 100})`, backgroundColor: leaveHex(b.colorKey) }}
                  />
                </div>
                <p className="mt-1 text-xs tabular-nums text-muted-foreground">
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
