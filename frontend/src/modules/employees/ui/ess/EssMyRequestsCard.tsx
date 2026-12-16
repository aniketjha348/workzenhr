"use client";

// ESS — my leave requests card and apply-leave dialog.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useMemo, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { CalendarPlus } from "lucide-react";
import { toast } from "sonner";
import { MutButton } from "@/components/shared/MutButton";
import { EmptyState } from "@/components/shared/EmptyState";
import { Field } from "@/components/shared/Field";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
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
    <Card>
      <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
        <CardTitle as="h2" className="text-sm font-semibold">My leave requests</CardTitle>
        <Button type="button" variant="outline" size="sm" onClick={() => setApplyOpen(true)}>
          <CalendarPlus className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Apply for leave
        </Button>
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
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      {open ? (
        <ApplyLeaveDialogBody
          key={balances.map((b) => b.leaveTypeId).join(",")}
          onOpenChange={onOpenChange}
          balances={balances}
        />
      ) : null}
    </Dialog>
  );
}

function ApplyLeaveDialogBody({
  onOpenChange, balances,
}: {
  onOpenChange: (open: boolean) => void;
  balances: LeaveBalanceDTO[];
}) {
  const qc = useQueryClient();
  const [leaveTypeId, setLeaveTypeId] = useState(balances[0]?.leaveTypeId ?? "");
  const [startDate, setStartDate] = useState(todayStr);
  const [endDate, setEndDate] = useState(todayStr);
  const [reason, setReason] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const fail = (key: string, message: string, controlId: string) => {
    setErrors((prev) => ({ ...prev, [key]: message }));
    document.getElementById(controlId)?.focus();
  };
  const clearError = (key: string) =>
    setErrors((prev) => {
      if (!prev[key]) return prev;
      const next = { ...prev };
      delete next[key];
      return next;
    });

  const estimatedDays = useMemo(() => {
    if (!startDate || !endDate || endDate < startDate) return null;
    const start = new Date(`${startDate}T00:00:00`);
    const end = new Date(`${endDate}T00:00:00`);
    if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return null;
    let count = 0;
    const cursor = new Date(start);
    while (cursor <= end && count < 366) {
      if (cursor.getDay() !== 0) count += 1;
      cursor.setDate(cursor.getDate() + 1);
    }
    return count;
  }, [startDate, endDate]);

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/leave/requests", { leaveTypeId, startDate, endDate, reason: reason.trim() }),
    onSuccess: () => {
      setSubmitError(null);
      toast.success("Leave request submitted for approval");
      void qc.invalidateQueries({ queryKey: ["tenant", "ess"] });
      onOpenChange(false);
    },
    onError: (err: Error) => {
      let msg = err.message;
      if (err instanceof ApiClientError) {
        if (err.code === "INSUFFICIENT_BALANCE") {
          msg = "Not enough leave balance for this request.";
        } else if (err.code === "OVERLAP") {
          msg = "You already have a pending or approved leave request overlapping these dates.";
        }
      }
      setSubmitError(msg);
      toast.error(msg);
    },
  });

  const selected = balances.find((b) => b.leaveTypeId === leaveTypeId);

  return (
    <DialogContent className="rounded-lg">
        <DialogHeader>
          <DialogTitle>Apply for leave</DialogTitle>
          <DialogDescription>
            Sundays and workspace holidays are excluded — the server counts the days for you.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-3">
          <Field label="Leave type" labelMode="labelledBy" labelId="ess-leave-type-label" error={errors.leaveType}>
            {(ids) => (
              <>
                <Select value={leaveTypeId} onValueChange={(v) => { setLeaveTypeId(v); clearError("leaveType"); }}>
                  <SelectTrigger
                    id="ess-leave-type"
                    aria-labelledby={ids.labelId}
                    aria-describedby={[errors.leaveType ? ids.errorId : null, selected && selected.available <= 0 ? "ess-leave-type-warning" : null].filter(Boolean).join(" ") || undefined}
                    aria-invalid={errors.leaveType ? true : undefined}
                    className="w-full"
                  >
                    <SelectValue placeholder="Select a leave type" />
                  </SelectTrigger>
                  <SelectContent>
                    {balances.map((b) => (
                      <SelectItem key={b.leaveTypeId} value={b.leaveTypeId}>
                        {b.leaveTypeName} · {b.available} available
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                {selected && selected.available <= 0 && (
                  <p id="ess-leave-type-warning" className="mt-1 text-xs text-warning-foreground dark:text-warning">You have no balance left for this type.</p>
                )}
              </>
            )}
          </Field>

          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Start date" error={errors.startDate} controlId="ess-leave-start">
              <Input id="ess-leave-start" type="date" value={startDate} onChange={(e) => { setStartDate(e.target.value); clearError("startDate"); clearError("endDate"); }} />
            </Field>
            <Field label="End date" error={errors.endDate} controlId="ess-leave-end">
              <Input id="ess-leave-end" type="date" value={endDate} onChange={(e) => { setEndDate(e.target.value); clearError("endDate"); }} />
            </Field>
          </div>
          {estimatedDays !== null && (
            <p className="text-xs text-muted-foreground tabular-nums">
              Estimated working days (excl. Sundays): <span className="font-medium text-foreground">{estimatedDays}</span> {estimatedDays === 1 ? "day" : "days"}
            </p>
          )}
          {submitError && <InlineErrorMessage message={submitError} />}

          <Field label="Reason" error={errors.reason} controlId="ess-leave-reason">
            <Textarea id="ess-leave-reason"
              className="min-h-20"
              value={reason}
              onChange={(e) => { setReason(e.target.value); clearError("reason"); }}
              placeholder="Share a short reason so your approver has context."
            />
          </Field>
        </div>

        <DialogFooter>
          <MutButton variant="outline" onClick={() => onOpenChange(false)}>Cancel</MutButton>
          <MutButton
            loading={mutation.isPending}
            onClick={() => {
              if (!leaveTypeId) {
                fail("leaveType", "Choose a leave type.", "ess-leave-type");
                return;
              }
              if (!startDate) {
                fail("startDate", "Choose a valid date range.", "ess-leave-start");
                return;
              }
              if (!endDate || endDate < startDate) {
                fail("endDate", "Choose a valid date range.", "ess-leave-end");
                return;
              }
              if (reason.trim().length < 3) {
                fail("reason", "Add a short reason (at least 3 characters).", "ess-leave-reason");
                return;
              }
              mutation.mutate();
            }}
          >
            Submit request
          </MutButton>
        </DialogFooter>
    </DialogContent>
  );
}
