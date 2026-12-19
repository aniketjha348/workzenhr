"use client";

import { useMemo, useState } from "react";
import { CircleAlert } from "lucide-react";
import { ColorDot } from "@/components/shared/ColorDot";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { countWorkingDays } from "@/modules/leave/ui/leave-working-days";
import { formatLeaveDays, leaveDaysLabel } from "./leave-format";
import { leaveColor } from "./leave-colors";
import {
  useLeaveBalances,
  useLeaveHolidays,
  useLeavePreview,
  useLeaveTypes,
  useSubmitLeaveRequest,
  useTenantSettings,
} from "@/modules/leave/services/leave-queries";
import type { LeavePreviewInput } from "@/modules/leave/services/leave-api";

export function ApplyLeaveDialog({
  open,
  onOpenChange,
  onApplied,
  initialTypeId,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onApplied: () => void;
  /** Optional type preselected by the caller (e.g. ESS balance-card Apply). */
  initialTypeId?: string;
}) {
  const [typeId, setTypeId] = useState("");
  const [start, setStart] = useState("");
  const [end, setEnd] = useState("");
  const [reason, setReason] = useState("");
  // V16 half-day: plain boolean on the wire; V64 adds the AM/PM session
  // (descriptive metadata — a half day debits 0.5 either way).
  const [halfDay, setHalfDay] = useState(false);
  const [halfDaySession, setHalfDaySession] = useState<"AM" | "PM">("AM");
  // V64: supporting-document reference, required past the type's threshold.
  const [documentNote, setDocumentNote] = useState("");

  const { data: types, isLoading: typesLoading, isError: typesIsError, error: typesError, refetch: refetchTypes } = useLeaveTypes({ enabled: open });
  // Cached alongside My Leave's balance cards; the server stays authoritative
  // on submit — this is context so a request is not written blind.
  const { data: balances } = useLeaveBalances();

  // Reset on open (guarded render-phase re-seed).
  const seedKey = open ? "open" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setTypeId(initialTypeId ?? "");
      setStart("");
      setEnd("");
      setReason("");
      setHalfDay(false);
      setHalfDaySession("AM");
      setDocumentNote("");
    }
  }

  // Half-day leave is a single working day: the end date tracks the start
  // date (and the end input is disabled) so the payload is start == end.
  const effectiveEnd = halfDay ? start : end;

  // Holidays for the years touched by the selected range (day-count mirror).
  const year1 = start ? start.slice(0, 4) : "";
  const year2 = effectiveEnd ? effectiveEnd.slice(0, 4) : "";
  const { data: holidays1 } = useLeaveHolidays(year1, open && !!year1);
  const { data: holidays2 } = useLeaveHolidays(year2, open && !!year2 && year2 !== year1);

  const holidayDates = useMemo(() => {
    const dates = [...(holidays1?.rows ?? []), ...(holidays2?.rows ?? [])].map((h) => h.date);
    return new Set(dates);
  }, [holidays1, holidays2]);

  // Tenant weekly-off days (shared cache key with the settings page);
  // defaults to Sunday-only until settings resolve — the server recount
  // on submit is authoritative either way.
  const { data: settingsData } = useTenantSettings({ enabled: open });
  const weeklyOffDays = settingsData?.organization?.weeklyOffDays ?? [0];

  const workingDays = start && effectiveEnd && start <= effectiveEnd ? countWorkingDays(start, effectiveEnd, holidayDates, weeklyOffDays) : 0;
  // Debited days mirror the server: a half-day on a working day debits 0.5.
  const effectiveDays = halfDay ? (workingDays > 0 ? 0.5 : 0) : workingDays;

  // Eligibility preview: the server mirrors every create gate (balance and
  // exceed behaviour, blackout, overlap, document rule, holiday/sandwich
  // context, department staffing) so a rejection is explained before submit.
  const previewInput: LeavePreviewInput | null =
    typeId && start && effectiveEnd && start <= effectiveEnd
      ? {
          leaveTypeId: typeId,
          startDate: start,
          endDate: effectiveEnd,
          ...(halfDay ? { halfDay: true, halfDaySession } : {}),
          ...(documentNote.trim() ? { documentNote: documentNote.trim() } : {}),
        }
      : null;
  const { data: preview } = useLeavePreview(previewInput, { enabled: open });
  const blockingReasons = preview?.blockingReasons ?? [];
  const blocked = blockingReasons.length > 0;
  const documentMissing = !!preview?.documentRequired && documentNote.trim().length === 0;

  const mutation = useSubmitLeaveRequest({ onSuccess: onApplied });

  const typeRows = types?.rows ?? [];
  const balanceRows = balances?.rows ?? [];
  const selectedType = typeRows.find((t) => t.id === typeId) ?? null;
  const selectedBalance = balanceRows.find((b) => b.leaveTypeId === typeId) ?? null;
  const overBalance =
    !!selectedBalance && effectiveDays > 0 && effectiveDays > Number(selectedBalance.available);
  const valid =
    !!typeId && !!start && !!effectiveEnd && start <= effectiveEnd
    && reason.trim().length >= 3 && effectiveDays > 0 && !blocked && !documentMissing;

  function submit() {
    if (!valid || mutation.isPending) return;
    mutation.mutate({
      body: {
        leaveTypeId: typeId,
        startDate: start,
        endDate: effectiveEnd,
        reason: reason.trim(),
        ...(halfDay ? { halfDay: true, halfDaySession } : {}),
        ...(documentNote.trim() ? { documentNote: documentNote.trim() } : {}),
      },
      daysLabel: leaveDaysLabel(effectiveDays),
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      dirty={Boolean(typeId || start || end || reason.trim())}
      onSubmit={submit}
      title="Apply for leave"
      description="Weekly off days and holidays are excluded — the server recount is authoritative."
      maxWidth="lg"
      footer={
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>Submit request</FormDialog.Submit>
        </FormDialog.Footer>
      }
    >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label id="leave-my-type-label">Leave type</Label>
            <Select value={typeId} onValueChange={setTypeId}>
              <SelectTrigger id="leave-my-type" aria-labelledby="leave-my-type-label" className="w-full">
                <SelectValue placeholder="Pick a type" />
              </SelectTrigger>
              <SelectContent>
                {typeRows.map((t) => {
                  const row = balanceRows.find((b) => b.leaveTypeId === t.id);
                  return (
                    <SelectItem key={t.id} value={t.id}>
                      <span className="inline-flex items-center gap-2">
                        <ColorDot color={leaveColor(t.colorKey)} />
                        {t.name}
                        <span className="text-xs text-muted-foreground">
                          {t.annualQuota}d/yr
                          {row ? ` · ${formatLeaveDays(row.available)} available` : ""}
                        </span>
                      </span>
                    </SelectItem>
                  );
                })}
              </SelectContent>
            </Select>
            {typesLoading ? (
              <p className="text-xs text-muted-foreground">Loading leave types…</p>
            ) : typesIsError ? (
              <InlineErrorMessage message={typesError?.message ?? "Couldn't load leave types."} error={typesError} onRetry={() => void refetchTypes()} />
            ) : typeRows.length === 0 ? (
              <p className="text-xs text-muted-foreground">No leave types are available yet — ask your admin to configure one.</p>
            ) : null}
            {selectedType && balances && selectedBalance && (
              <p className="text-xs text-muted-foreground">
                Available balance:{" "}
                <span className="font-medium tabular-nums text-foreground">
                  {formatLeaveDays(selectedBalance.available)}
                </span>{" "}
                of {formatLeaveDays(selectedBalance.entitled)} days
                {Number(selectedBalance.pending) > 0
                  ? ` · ${formatLeaveDays(selectedBalance.pending)} pending approval`
                  : ""}
              </p>
            )}
            {selectedType && balances && !selectedBalance && (
              <p className="text-xs text-muted-foreground">No leave balance is allocated for this type yet.</p>
            )}
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="leave-start">From</Label>
              <Input
                id="leave-start"
                type="date"
                value={start}
                onChange={(e) => {
                  setStart(e.target.value);
                  if (halfDay) setEnd(e.target.value);
                }}
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="leave-end">To</Label>
              <Input
                id="leave-end"
                type="date"
                value={effectiveEnd}
                min={start}
                disabled={halfDay}
                aria-disabled={halfDay || undefined}
                onChange={(e) => setEnd(e.target.value)}
              />
            </div>
          </div>
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              className="h-4 w-4 accent-primary focus-visible:outline-2 focus-visible:outline-offset-2"
              checked={halfDay}
              onChange={(e) => {
                setHalfDay(e.target.checked);
                if (e.target.checked && start) setEnd(start);
              }}
            />
            Half day
            <span className="text-xs text-muted-foreground">(single working day, debits ½ day)</span>
          </label>
          {halfDay && (
            <div className="flex items-center gap-2">
              <Label htmlFor="leave-half-session" className="text-sm">Session</Label>
              <Select value={halfDaySession} onValueChange={(v) => setHalfDaySession(v as "AM" | "PM")}>
                <SelectTrigger id="leave-half-session" className="w-40">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="AM">Morning (AM)</SelectItem>
                  <SelectItem value="PM">Afternoon (PM)</SelectItem>
                </SelectContent>
              </Select>
            </div>
          )}
          {start && effectiveEnd && (
            <p className="rounded-md border bg-muted/40 px-3 py-2 text-sm">
              <span className="font-semibold tabular-nums">{formatLeaveDays(effectiveDays)}</span>{" "}
              {halfDay ? "working day (half-day leave)" : `working day${workingDays === 1 ? "" : "s"}`} counted
              (weekly offs excluded; holidays follow the type&apos;s sandwich rule)
              {start <= effectiveEnd && effectiveDays === 0 && (
                <span className="text-muted-foreground">
                  {halfDay ? " — pick a working day." : " — pick a range with working days."}
                </span>
              )}
            </p>
          )}
          {preview && (
            <div className="space-y-2 rounded-md border bg-muted/30 px-3 py-2 text-xs">
              <p className="font-medium text-foreground">What will happen</p>
              {preview.segments.map((s) => (
                <p key={s.year} className="text-muted-foreground">
                  <span className="font-medium text-foreground">{s.year}</span>:{" "}
                  <span className="tabular-nums">{formatLeaveDays(s.available)} available</span>{" "}
                  of {formatLeaveDays(Number(s.entitled) + Number(s.carriedForward))} entitled ·{" "}
                  {formatLeaveDays(s.used)} used · {formatLeaveDays(s.pending)} pending →{" "}
                  <span
                    className={
                      Number(s.remainingAfter) < 0
                        ? "font-medium text-warning-foreground dark:text-warning"
                        : "font-medium text-foreground"
                    }
                  >
                    {formatLeaveDays(s.remainingAfter)} left after this request
                  </span>
                </p>
              ))}
              {(preview.weeklyOffDaysInRange > 0 || preview.holidayDatesInRange.length > 0) && (
                <p className="text-muted-foreground">
                  {preview.weeklyOffDaysInRange > 0 && (
                    <>
                      {preview.weeklyOffDaysInRange} weekly-off day
                      {preview.weeklyOffDaysInRange === 1 ? "" : "s"}
                    </>
                  )}
                  {preview.weeklyOffDaysInRange > 0 && preview.holidayDatesInRange.length > 0 && " and "}
                  {preview.holidayDatesInRange.length > 0 && (
                    <>
                      {preview.holidayDatesInRange.length} holiday
                      {preview.holidayDatesInRange.length === 1 ? "" : "s"} (
                      {preview.holidayDatesInRange.join(", ")})
                    </>
                  )}{" "}
                  fall inside this range.{" "}
                  {preview.sandwichPolicy === "NONE"
                    ? "Weekly offs are excluded; holidays count as leave days unless the type has a sandwich rule."
                    : `The sandwich rule (${preview.sandwichPolicy.replace(/_/g, " ").toLowerCase()}) decides which of them count.`}
                </p>
              )}
              {preview.staffing.onLeaveCount > 0 && (
                <p className="text-muted-foreground">
                  {preview.staffing.onLeaveCount} teammate
                  {preview.staffing.onLeaveCount === 1 ? "" : "s"} already on leave on these dates
                  {preview.staffing.names.length > 0 ? `: ${preview.staffing.names.join(", ")}` : ""}.
                </p>
              )}
              {preview.warnings.map((warning) => (
                <p
                  key={warning}
                  className="flex items-start gap-2 text-warning-foreground dark:text-warning"
                >
                  <CircleAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                  <span>{warning}</span>
                </p>
              ))}
            </div>
          )}
          {blocked && (
            <div
              role="alert"
              className="rounded-md border border-danger/40 bg-danger-subtle px-3 py-2 text-xs text-danger"
            >
              <p className="font-medium">This request cannot be submitted as entered:</p>
              <ul className="mt-1 list-disc space-y-0.5 pl-4">
                {blockingReasons.map((blockingReason) => (
                  <li key={blockingReason}>{blockingReason}</li>
                ))}
              </ul>
            </div>
          )}
          {overBalance && selectedBalance && (
            <p
              role="status"
              className="flex items-start gap-2 rounded-md border border-warning/40 bg-warning-subtle px-3 py-2 text-xs text-warning-foreground dark:text-warning"
            >
              <CircleAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span>
                This request is {leaveDaysLabel(effectiveDays)} but only{" "}
                {leaveDaysLabel(selectedBalance.available)} available. It may be rejected or leave a negative balance.
              </span>
            </p>
          )}
          {preview?.documentRequired && (
            <div className="space-y-1.5">
              <Label htmlFor="leave-document">Supporting document reference</Label>
              <Input
                id="leave-document"
                value={documentNote}
                maxLength={500}
                onChange={(e) => setDocumentNote(e.target.value)}
                placeholder="e.g. Medical certificate MC-2026-04 (uploaded under Documents)"
                aria-invalid={documentMissing || undefined}
                aria-describedby="leave-document-hint"
              />
              <p id="leave-document-hint" className="text-xs text-muted-foreground">
                Requests longer than {preview.documentRequiredAfterDays} days need a supporting document.
                Upload it under Documents, then reference it here.
              </p>
            </div>
          )}
          <div className="space-y-1.5">
            <Label htmlFor="leave-reason">Reason</Label>
            <Textarea
              id="leave-reason"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="e.g. Family function out of town"
              rows={3}
            />
          </div>
        </div>
    </FormDialog>
  );
}
