"use client";

// Work From Home policy dialog (issue #64, settings:manage). Edits the
// tenant-level policy stored by PUT /attendance/wfh/policy; the same rules are
// enforced server-side on create.

import { useState } from "react";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useUpdateWfhPolicy } from "@/modules/attendance/services/att-wfh-queries";
import type { WfhPolicyDTO } from "@/modules/attendance/services/att-wfh-api";

export function WfhPolicyDialog({
  open,
  onOpenChange,
  policy,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  policy: WfhPolicyDTO;
}) {
  const [enabled, setEnabled] = useState(policy.enabled);
  const [maxDaysPerRequest, setMaxDaysPerRequest] = useState(String(policy.maxDaysPerRequest));
  const [maxDaysPerMonth, setMaxDaysPerMonth] = useState(String(policy.maxDaysPerMonth));
  const [minNoticeDays, setMinNoticeDays] = useState(String(policy.minNoticeDays));
  const [allowHalfDay, setAllowHalfDay] = useState(policy.allowHalfDay);
  const [requireReason, setRequireReason] = useState(policy.requireReason);
  const [seededKey, setSeededKey] = useState<string | null>(null);

  const seedKey = open ? JSON.stringify(policy) : null;
  if (seedKey !== seededKey) {
    setSeededKey(seedKey);
    if (seedKey !== null) {
      setEnabled(policy.enabled);
      setMaxDaysPerRequest(String(policy.maxDaysPerRequest));
      setMaxDaysPerMonth(String(policy.maxDaysPerMonth));
      setMinNoticeDays(String(policy.minNoticeDays));
      setAllowHalfDay(policy.allowHalfDay);
      setRequireReason(policy.requireReason);
    }
  }

  const mutation = useUpdateWfhPolicy({ onSuccess: () => onOpenChange(false) });
  const perRequest = Number(maxDaysPerRequest);
  const perMonth = Number(maxDaysPerMonth);
  const notice = Number(minNoticeDays);
  const valid =
    Number.isInteger(perRequest) && perRequest >= 1 && perRequest <= 90 &&
    Number.isInteger(perMonth) && perMonth >= 1 && perMonth <= 31 &&
    Number.isInteger(notice) && notice >= 0 && notice <= 60;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Work from home policy"
      description="Server-enforced rules for every WFH request in this workspace."
      maxWidth="md"
      dirty={false}
      submitting={mutation.isPending}
      onSubmit={() => {
        if (!valid) return;
        mutation.mutate({
          enabled,
          maxDaysPerRequest: perRequest,
          maxDaysPerMonth: perMonth,
          minNoticeDays: notice,
          allowHalfDay,
          requireReason,
        });
      }}
    >
      <div className="grid gap-4">
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 accent-primary"
            checked={enabled}
            onChange={(e) => setEnabled(e.target.checked)}
          />
          Allow work from home requests
        </label>
        <div className="grid gap-3 sm:grid-cols-3">
          <div className="space-y-1.5">
            <Label htmlFor="wfh-max-request">Max days per request</Label>
            <Input
              id="wfh-max-request"
              type="number"
              min={1}
              max={90}
              value={maxDaysPerRequest}
              onChange={(e) => setMaxDaysPerRequest(e.target.value)}
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="wfh-max-month">Max days per month</Label>
            <Input
              id="wfh-max-month"
              type="number"
              min={1}
              max={31}
              value={maxDaysPerMonth}
              onChange={(e) => setMaxDaysPerMonth(e.target.value)}
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="wfh-notice">Min notice (days)</Label>
            <Input
              id="wfh-notice"
              type="number"
              min={0}
              max={60}
              value={minNoticeDays}
              onChange={(e) => setMinNoticeDays(e.target.value)}
            />
          </div>
        </div>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 accent-primary"
            checked={allowHalfDay}
            onChange={(e) => setAllowHalfDay(e.target.checked)}
          />
          Allow half-day requests (single date)
        </label>
        <label className="flex items-center gap-2 text-sm">
          <input
            type="checkbox"
            className="h-4 w-4 accent-primary"
            checked={requireReason}
            onChange={(e) => setRequireReason(e.target.checked)}
          />
          Require a reason
        </label>
        {!valid && (
          <p role="alert" className="text-xs font-medium text-destructive">
            Use whole numbers: 1–90 days per request, 1–31 days per month, 0–60 notice days.
          </p>
        )}
      </div>
    </FormDialog>
  );
}
