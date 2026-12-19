"use client";

// ESS — my leave requests card.
// Reuses the Leave module's ApplyLeaveDialog so ESS and /app/leave share one
// source of truth (weekly offs, holidays, half-day, sandwich preview, conflicts).

import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { CalendarPlus } from "lucide-react";
import { EmptyState } from "@/components/shared/EmptyState";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { LeaveTypePill } from "@/modules/leave/ui/LeaveTypePill";
import { ApplyLeaveDialog } from "@/modules/leave/ui/ApplyLeaveDialog";
import { employeeKeys } from "@/modules/employees/services/employee-keys";
import { fmtDate } from "@/shared/utils/format";
import type { LeaveBalanceDTO, LeaveRequestDTO } from "@/modules/leave/types";


export function MyRequestsCard({
  requests,
  canApply = false,
}: {
  requests: LeaveRequestDTO[];
  balances?: LeaveBalanceDTO[];
  canApply?: boolean;
}) {
  const qc = useQueryClient();
  const [applyOpen, setApplyOpen] = useState(false);

  const range = (r: LeaveRequestDTO) =>
    r.startDate === r.endDate ? fmtDate(r.startDate) : `${fmtDate(r.startDate)} – ${fmtDate(r.endDate)}`;

  return (
    <Card>
      <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
        <CardTitle as="h2" className="text-sm font-semibold">My leave requests</CardTitle>
        {canApply && (
          <Button type="button" variant="outline" size="sm" onClick={() => setApplyOpen(true)}>
            <CalendarPlus className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Apply for leave
          </Button>
        )}
      </CardHeader>
      <CardContent>
        {requests.length === 0 ? (
          <EmptyState title="No leave requests yet." className="py-6" />
        ) : (
          <ul className="divide-y">
            {requests.map((r) => (
              <li key={r.id} className="flex flex-wrap items-center gap-x-3 gap-y-1.5 py-2.5 first:pt-0 last:pb-0">
                <LeaveTypePill name={r.leaveTypeName} colorKey={r.colorKey} />
                <span className="text-sm text-muted-foreground">{range(r)}</span>
                <span className="text-xs text-muted-foreground">
                  {r.days} {r.days === 1 ? "day" : "days"}
                </span>
                <span className="ml-auto"><StatusBadge value={r.status} /></span>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
      {canApply && (
        <ApplyLeaveDialog
          open={applyOpen}
          onOpenChange={setApplyOpen}
          onApplied={() => {
            setApplyOpen(false);
            void qc.invalidateQueries({ queryKey: employeeKeys.ess() });
          }}
        />
      )}
    </Card>
  );
}
