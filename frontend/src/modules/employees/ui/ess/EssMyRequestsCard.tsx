"use client";

// ESS — my leave requests card and apply-leave dialog.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { CalendarPlus } from "lucide-react";
import { toast } from "sonner";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { LeaveTypePill } from "@/modules/leave/ui/LeaveTypePill";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import { fmtDate, todayStr } from "@/shared/utils/format";
import type { LeaveBalanceDTO, LeaveRequestDTO } from "@/modules/leave/types";


export function MyRequestsCard({ requests, balances }: { requests: LeaveRequestDTO[]; balances: LeaveBalanceDTO[] }) {
  const [applyOpen, setApplyOpen] = useState(false);

  const range = (r: LeaveRequestDTO) =>
    r.startDate === r.endDate ? fmtDate(r.startDate) : `${fmtDate(r.startDate)} – ${fmtDate(r.endDate)}`;

  return (
    <Card className="shadow-xs">
      <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
        <CardTitle className="text-sm font-medium">My leave requests</CardTitle>
        <Button size="sm" onClick={() => setApplyOpen(true)}>
          <CalendarPlus className="mr-1.5 h-3.5 w-3.5" /> Apply for leave
        </Button>
      </CardHeader>
      <CardContent>
        {requests.length === 0 ? (
          <p className="py-8 text-center text-sm text-muted-foreground">No leave requests yet.</p>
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
      <ApplyLeaveDialog open={applyOpen} onOpenChange={setApplyOpen} balances={balances} />
    </Card>
  );
}

function ApplyLeaveDialog({
  open, onOpenChange, balances,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  balances: LeaveBalanceDTO[];
}) {
  const qc = useQueryClient();
  const [leaveTypeId, setLeaveTypeId] = useState("");
  const [startDate, setStartDate] = useState(todayStr());
  const [endDate, setEndDate] = useState(todayStr());
  const [reason, setReason] = useState("");
  const [syncKey, setSyncKey] = useState("");

  const nextKey = `${open}-${balances.map((b) => b.leaveTypeId).join(",")}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setLeaveTypeId(balances[0]?.leaveTypeId ?? "");
      setStartDate(todayStr());
      setEndDate(todayStr());
      setReason("");
    }
  }

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/leave/requests", { leaveTypeId, startDate, endDate, reason: reason.trim() }),
    onSuccess: () => {
      toast.success("Leave request submitted for approval");
      void qc.invalidateQueries({ queryKey: ["tenant", "ess"] });
      onOpenChange(false);
    },
    onError: (err: Error) => {
      if (err instanceof ApiClientError) {
        if (err.code === "INSUFFICIENT_BALANCE") {
          toast.error("Not enough leave balance for this request.");
          return;
        }
        if (err.code === "OVERLAP") {
          toast.error("You already have a pending or approved leave request overlapping these dates.");
          return;
        }
      }
      toast.error(err.message);
    },
  });

  const selected = balances.find((b) => b.leaveTypeId === leaveTypeId);

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!mutation.isPending) onOpenChange(o); }}>
      <DialogContent className="rounded-lg">
        <DialogHeader>
          <DialogTitle>Apply for leave</DialogTitle>
          <DialogDescription>
            Sundays and workspace holidays are excluded — the server counts the days for you.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-3">
          <div>
            <Label id="ess-leave-type-label" className="text-xs text-muted-foreground">Leave type</Label>
            <Select value={leaveTypeId} onValueChange={setLeaveTypeId}>
              <SelectTrigger id="ess-leave-type" aria-labelledby="ess-leave-type-label" className="mt-1 w-full"><SelectValue placeholder="Select a leave type" /></SelectTrigger>
              <SelectContent>
                {balances.map((b) => (
                  <SelectItem key={b.leaveTypeId} value={b.leaveTypeId}>
                    {b.leaveTypeName} · {b.available} available
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {selected && selected.available <= 0 && (
              <p className="mt-1 text-xs text-warning dark:text-warning">You have no balance left for this type.</p>
            )}
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <Label htmlFor="ess-leave-start" className="text-xs text-muted-foreground">Start date</Label>
              <Input id="ess-leave-start" type="date" className="mt-1" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
            </div>
            <div>
              <Label htmlFor="ess-leave-end" className="text-xs text-muted-foreground">End date</Label>
              <Input id="ess-leave-end" type="date" className="mt-1" value={endDate} onChange={(e) => setEndDate(e.target.value)} />
            </div>
          </div>

          <div>
            <Label htmlFor="ess-leave-reason" className="text-xs text-muted-foreground">Reason</Label>
            <Textarea id="ess-leave-reason"
              className="mt-1 min-h-20"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Share a short reason so your approver has context."
            />
          </div>
        </div>

        <DialogFooter>
          <MutButton variant="outline" onClick={() => onOpenChange(false)}>Cancel</MutButton>
          <MutButton
            loading={mutation.isPending}
            onClick={() => {
              if (!leaveTypeId) {
                toast.error("Choose a leave type.");
                return;
              }
              if (!startDate || !endDate || endDate < startDate) {
                toast.error("Choose a valid date range.");
                return;
              }
              if (reason.trim().length < 3) {
                toast.error("Add a short reason (at least 3 characters).");
                return;
              }
              mutation.mutate();
            }}
          >
            Submit request
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
