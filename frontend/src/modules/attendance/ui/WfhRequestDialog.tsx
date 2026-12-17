"use client";

// Work From Home request dialog (issue #64). Dates default to today and use
// the native date input; half-day is offered only when the tenant policy
// allows it, and the policy limits are shown inline so the server's rules are
// visible before submit. The server remains the source of truth and returns
// the real validation message.

import { useState } from "react";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { todayStr } from "@/shared/utils/format";
import { useCreateWfhRequest } from "@/modules/attendance/services/att-wfh-queries";
import type { WfhPolicyDTO } from "@/modules/attendance/services/att-wfh-api";

export function WfhRequestDialog({
  open,
  onOpenChange,
  policy,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  policy: WfhPolicyDTO | undefined;
}) {
  const [startDate, setStartDate] = useState(() => todayStr());
  const [endDate, setEndDate] = useState(() => todayStr());
  const [halfDay, setHalfDay] = useState(false);
  const [reason, setReason] = useState("");
  const [seeded, setSeeded] = useState(false);

  if (open && !seeded) {
    const today = todayStr();
    setSeeded(true);
    setStartDate(today);
    setEndDate(today);
    setHalfDay(false);
    setReason("");
  }
  if (!open && seeded) {
    setSeeded(false);
  }

  const mutation = useCreateWfhRequest({ onSuccess: () => onOpenChange(false) });
  const allowHalfDay = policy?.allowHalfDay !== false;
  const requireReason = policy?.requireReason !== false;
  const singleDay = startDate !== "" && startDate === endDate;
  const effectiveHalfDay = halfDay && allowHalfDay && singleDay;
  const invalidRange = startDate === "" || endDate === "" || endDate < startDate;
  const missingReason = requireReason && reason.trim() === "";
  const canSave = !invalidRange && !missingReason && !mutation.isPending;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Request work from home"
      description="Your approver or HR reviews the request. Date conflicts and policy limits are validated by the server."
      maxWidth="md"
      dirty={reason.trim() !== "" || halfDay}
      submitting={mutation.isPending}
      onSubmit={() => {
        if (!canSave) return;
        mutation.mutate({
          startDate,
          endDate,
          halfDay: effectiveHalfDay,
          reason: reason.trim() || undefined,
        });
      }}
    >
      <div className="grid gap-4">
        <div className="grid gap-3 sm:grid-cols-2">
          <div className="space-y-1.5">
            <Label htmlFor="wfh-start">From <span aria-hidden="true" className="text-destructive">*</span></Label>
            <Input
              id="wfh-start"
              type="date"
              value={startDate}
              min={todayStr()}
              onChange={(e) => setStartDate(e.target.value)}
              required
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="wfh-end">To <span aria-hidden="true" className="text-destructive">*</span></Label>
            <Input
              id="wfh-end"
              type="date"
              value={endDate}
              min={startDate || todayStr()}
              onChange={(e) => setEndDate(e.target.value)}
              required
            />
          </div>
        </div>

        {allowHalfDay && (
          <label className="flex items-start gap-2 text-sm">
            <input
              type="checkbox"
              className="mt-0.5 h-4 w-4 accent-primary"
              checked={effectiveHalfDay}
              disabled={!singleDay}
              onChange={(e) => setHalfDay(e.target.checked)}
            />
            <span>
              Half day (single date only)
              {!singleDay && (
                <span className="block text-xs text-muted-foreground">
                  Pick the same From and To date to request a half day.
                </span>
              )}
            </span>
          </label>
        )}

        <div className="space-y-1.5">
          <Label htmlFor="wfh-reason">
            Reason{" "}
            {requireReason && <span aria-hidden="true" className="text-destructive">*</span>}
          </Label>
          <Textarea
            id="wfh-reason"
            rows={3}
            maxLength={500}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="e.g. Home internet installation, family care"
          />
        </div>

        {policy && (
          <p className="text-xs text-muted-foreground">
            Policy: up to {policy.maxDaysPerRequest} day(s) per request, {policy.maxDaysPerMonth} day(s) per
            month{policy.minNoticeDays > 0 ? `, at least ${policy.minNoticeDays} day(s) notice` : ""}.
            Weekly off days and holidays do not count as working days.
          </p>
        )}

        {invalidRange && (
          <p role="alert" className="text-xs font-medium text-destructive">
            End date cannot be before start date.
          </p>
        )}
      </div>
    </FormDialog>
  );
}
