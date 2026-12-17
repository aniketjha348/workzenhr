"use client";

// WorkZen HR — Onboarding & Exit: initiate-exit dialog. Split from
// ExitsTab.tsx (behavior-preserving refactor).

import { useState } from "react";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { EMPTY_EXIT_FORM, EXIT_TYPE_LABELS, EXIT_TYPES } from "./exit-constants";
import type { ExitForm } from "./exit-types";
import { useEmployeeOptions } from "./use-employee-options";

export function InitiateExitDialog({
  open,
  onOpenChange,
  loading,
  onSubmit,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: ExitForm) => void;
}) {
  const [form, setForm] = useState<ExitForm>(EMPTY_EXIT_FORM);
  const employees = useEmployeeOptions("exit", open);

  // Re-seed whenever the dialog opens (guarded render-phase reset).
  const seedKey = open ? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setForm(EMPTY_EXIT_FORM());
  }

  const datesInvalid =
    Boolean(form.noticeDate) && Boolean(form.lastWorkingDate) && form.lastWorkingDate < form.noticeDate;
  const canSave =
    Boolean(form.employeeId) &&
    Boolean(form.type) &&
    form.reason.trim().length >= 3 &&
    Boolean(form.noticeDate) &&
    Boolean(form.lastWorkingDate) &&
    !datesInvalid;

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Initiate exit</DialogTitle>
          <DialogDescription>
            The employee moves to their notice period and an offboarding checklist is generated from active EXIT
            templates.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="exit-employee">Employee</Label>
            {employees.isError ? (
              <InlineErrorMessage message={employees.error.message} error={employees.error} onRetry={() => void employees.refetch()} />
            ) : (
              <Select value={form.employeeId} onValueChange={(v) => setForm({ ...form, employeeId: v })}>
                <SelectTrigger id="exit-employee" className="w-full">
                  <SelectValue placeholder={employees.isLoading ? "Loading employees…" : "Pick an employee"} />
                </SelectTrigger>
                <SelectContent>
                  {(employees.data ?? []).length === 0 && !employees.isLoading && (
                    <div className="px-3 py-2 text-sm text-muted-foreground">No employees available to exit.</div>
                  )}
                  {(employees.data ?? []).map((e) => (
                    <SelectItem key={e.id} value={e.id}>
                      {e.name} · {e.employeeCode}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="exit-type">Exit type</Label>
              <Select value={form.type} onValueChange={(v) => setForm({ ...form, type: v })}>
                <SelectTrigger id="exit-type" className="w-full">
                  <SelectValue placeholder="Pick a type" />
                </SelectTrigger>
                <SelectContent>
                  {EXIT_TYPES.map((t) => (
                    <SelectItem key={t} value={t}>
                      {EXIT_TYPE_LABELS[t]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="exit-notice-date">Notice date</Label>
              <Input
                id="exit-notice-date"
                type="date"
                value={form.noticeDate}
                onChange={(e) => setForm({ ...form, noticeDate: e.target.value })}
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="exit-lwd">Last working day</Label>
            <Input
              id="exit-lwd"
              type="date"
              value={form.lastWorkingDate}
              onChange={(e) => setForm({ ...form, lastWorkingDate: e.target.value })}
            />
            {datesInvalid && (
              <p className="text-xs text-danger dark:text-danger">
                The last working day cannot be before the notice date.
              </p>
            )}
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="exit-reason">Reason</Label>
            <Textarea
              id="exit-reason"
              rows={3}
              value={form.reason}
              onChange={(e) => setForm({ ...form, reason: e.target.value })}
              placeholder="e.g. Resigned to pursue an opportunity abroad"
            />
            <p className="text-xs text-muted-foreground">At least 3 characters — recorded on the exit record.</p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="exit-notes">Notes (optional)</Label>
            <Textarea
              id="exit-notes"
              rows={2}
              value={form.notes}
              onChange={(e) => setForm({ ...form, notes: e.target.value })}
              placeholder="e.g. Knowledge transfer to Priya over the notice period"
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!canSave} onClick={() => onSubmit(form)}>
            Initiate exit
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
