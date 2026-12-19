"use client";

// Attendance punch-correction request dialog. Opens either pre-targeted on a
// record row (Today / Records / My attendance), free-form from the Corrections
// tab, or re-seeded from a rejected request ("request again").
//
// Issue #109 depth: a dry-run preview line shows the payroll impact (LOP
// delta, worked vs expected) before submission, an optional evidence link
// travels with the request, and a finalized payroll period visibly blocks the
// submit with the run status as reason.

import { useMemo, useState } from "react";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import { fmtDate, todayStr } from "@/shared/utils/format";
import { timeInputValue } from "@/shared/utils/date-utils";
import { buildCorrectionBody } from "@/modules/attendance/ui/correction-payload";
import {
  useAttendancePeriodLocks,
  useCorrectionPreview,
  useOwnRecentRecords,
  useSubmitCorrectionRequest,
} from "@/modules/attendance/services/att-queries";
import {
  correctionImpactLine,
  lockForDate,
  periodLockMessage,
  safeEvidenceUrl,
} from "@/modules/attendance/ui/attendance-insights";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

/** Pre-fill from a rejected correction (resubmission path). */
export interface CorrectionSeed {
  attendanceId: string;
  date: string;
  checkIn: string | null;
  checkOut: string | null;
  reason: string;
  evidenceUrl?: string | null;
}

interface CorrectionTarget {
  id: string;
  date: string;
  checkIn: string | null;
  checkOut: string | null;
}

export function CorrectionDialog({
  open,
  onOpenChange,
  record,
  seed = null,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Pre-selected record (row menu). When null the user picks one of their own. */
  record?: AttendanceRecordDTO | null;
  /** Resubmission pre-fill; wins over the own-records picker when set. */
  seed?: CorrectionSeed | null;
}) {
  const [selectedId, setSelectedId] = useState<string>("");
  const [checkIn, setCheckIn] = useState("");
  const [checkOut, setCheckOut] = useState("");
  const [reason, setReason] = useState("");
  const [evidenceUrl, setEvidenceUrl] = useState("");

  // Own recent records (server self-scopes the list endpoint). Skipped when the
  // target is already known (row action or resubmission seed).
  const { data: ownRecords, isLoading: ownLoading, isError: ownError, refetch: refetchOwn } = useOwnRecentRecords({
    enabled: open && !record && !seed,
  });

  const options = useMemo(
    () => (ownRecords?.rows ?? []).slice().sort((a, b) => (a.date < b.date ? 1 : -1)),
    [ownRecords]
  );

  const picked = record ?? options.find((r) => r.id === selectedId) ?? null;
  const target: CorrectionTarget | null = seed
    ? {
        id: seed.attendanceId,
        date: seed.date,
        checkIn: seed.checkIn,
        checkOut: seed.checkOut,
      }
    : picked
      ? { id: picked.id, date: picked.date, checkIn: picked.checkIn, checkOut: picked.checkOut }
      : null;

  // Reset whenever the dialog opens / the targeted record changes (render-phase
  // re-seed — the guarded pattern from the React docs, no cascading effects).
  const seedKey = open ? (record?.id ?? seed?.attendanceId ?? "pick") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  // Dirty baseline for the discard guard: the seeded values as of open.
  const [baseline, setBaseline] = useState("");
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const seededValues = {
        selectedId: record?.id ?? seed?.attendanceId ?? "",
        checkIn: timeInputValue(record?.checkIn ?? seed?.checkIn ?? null),
        checkOut: timeInputValue(record?.checkOut ?? seed?.checkOut ?? null),
        reason: seed?.reason ?? "",
        evidenceUrl: seed?.evidenceUrl ?? "",
      };
      setSelectedId(seededValues.selectedId);
      setCheckIn(seededValues.checkIn);
      setCheckOut(seededValues.checkOut);
      setReason(seededValues.reason);
      setEvidenceUrl(seededValues.evidenceUrl);
      setBaseline(JSON.stringify(seededValues));
    }
  }
  const dirty =
    baseline !== "" &&
    JSON.stringify({ selectedId, checkIn, checkOut, reason, evidenceUrl }) !== baseline;

  // Payroll impact dry run: same payload builder as submit, so the preview is
  // exactly what approval would write.
  const previewBody = target ? buildCorrectionBody(target, checkIn, checkOut, "preview") : null;
  const preview = useCorrectionPreview({
    attendanceId: target?.id ?? "",
    checkIn: previewBody?.requestedCheckIn,
    checkOut: previewBody?.requestedCheckOut,
    enabled: open && !!target && !!(checkIn || checkOut),
  });

  // Period lock for the target date (banner/block with the payroll status).
  const lockDate = target?.date ?? todayStr();
  const { data: periodLocks } = useAttendancePeriodLocks(lockDate, lockDate, {
    enabled: open && !!target,
  });
  const lock = lockForDate(periodLocks?.locks, target?.date);

  const evidenceValid = evidenceUrl.trim() === "" || safeEvidenceUrl(evidenceUrl) !== null;

  const mutation = useSubmitCorrectionRequest({ onSuccess: () => onOpenChange(false) });

  const canSave =
    !!target &&
    reason.trim().length >= 3 &&
    (!!checkIn || !!checkOut) &&
    !lock &&
    evidenceValid &&
    !preview.isError;

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={seed ? "Request this correction again" : "Request a punch correction"}
      description="Your manager or HR reviews the request. Approved times replace the punches on the record."
      maxWidth="lg"
      dirty={dirty}
      submitting={mutation.isPending}
      footer={null}
      onSubmit={() => {
        if (!canSave || mutation.isPending || !target) return;
        // Anchors each time to the date the record already stores for that
        // punch and lets the server normalize overnight pairs (see
        // ./correction-payload).
        mutation.mutate(buildCorrectionBody(target, checkIn, checkOut, reason, evidenceUrl));
      }}
    >
      {record || seed ? (
        <div className="rounded-md border bg-muted/40 px-3 py-2 text-sm">
          <span className="font-medium">{fmtDate(target?.date ?? "")}</span>
          <span className="text-muted-foreground">
            {" "}· current punches {timeInputValue(target?.checkIn) || "—"} – {timeInputValue(target?.checkOut) || "—"}
          </span>
        </div>
      ) : (
        <div className="space-y-1.5">
          <Label htmlFor="correction-record">Attendance record <span aria-hidden="true" className="text-destructive">*</span></Label>
          <Select value={selectedId} onValueChange={setSelectedId}>
            <SelectTrigger id="correction-record" className="w-full" aria-required="true">
              <SelectValue placeholder={ownLoading ? "Loading your records…" : "Pick a date"} />
            </SelectTrigger>
            <SelectContent>
              {options.length === 0 && !ownLoading && (
                <div className="px-3 py-2 text-sm text-muted-foreground">
                  {ownError ? (
                    <span className="text-destructive">
                      Couldn&apos;t load your records.{" "}
                      <button type="button" className="underline" onClick={() => refetchOwn()}>Try again</button>
                    </span>
                  ) : (
                    "No attendance records in the last 30 days."
                  )}
                </div>
              )}
              {options.map((r) => (
                <SelectItem key={r.id} value={r.id}>
                  {fmtDate(r.date)} — {timeInputValue(r.checkIn) || "—"} to {timeInputValue(r.checkOut) || "—"} ({r.status})
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor="correction-in">Corrected check-in</Label>
          <Input id="correction-in" type="time" value={checkIn} onChange={(e) => setCheckIn(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="correction-out">Corrected check-out</Label>
          <Input id="correction-out" type="time" value={checkOut} onChange={(e) => setCheckOut(e.target.value)} />
        </div>
      </div>

      {(checkIn || checkOut) && target && (
        <div
          role="status"
          className={
            lock
              ? "rounded-md border border-warning/40 bg-warning-subtle px-3 py-2 text-xs text-warning"
              : preview.isError
                ? "rounded-md border border-destructive/30 bg-destructive/5 px-3 py-2 text-xs text-destructive"
                : "rounded-md border bg-muted/40 px-3 py-2 text-xs text-muted-foreground"
          }
        >
          {lock ? (
            <span>{periodLockMessage(lock)}</span>
          ) : preview.isLoading ? (
            "Checking payroll impact…"
          ) : preview.isError ? (
            <span>{(preview.error as Error).message}</span>
          ) : preview.data ? (
            <span>
              <span className="font-medium text-foreground">Payroll impact:</span>{" "}
              {correctionImpactLine(preview.data)}
            </span>
          ) : (
            "Payroll impact unavailable."
          )}
        </div>
      )}

      <div className="space-y-1.5">
        <Label htmlFor="correction-reason">Reason <span aria-hidden="true" className="text-destructive">*</span></Label>
        <Textarea
          id="correction-reason"
          required
          aria-required="true"
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          placeholder="e.g. Forgot to check out — left at 18:40 after the release."
          rows={3}
        />
        <p className="text-xs text-muted-foreground">At least 3 characters. At least one corrected time is required.</p>
      </div>

      <div className="space-y-1.5">
        <Label htmlFor="correction-evidence">Evidence link (optional)</Label>
        <Input
          id="correction-evidence"
          type="url"
          inputMode="url"
          value={evidenceUrl}
          onChange={(e) => setEvidenceUrl(e.target.value)}
          placeholder="https://… screenshot, mail or document link"
          aria-invalid={!evidenceValid}
        />
        <p className={evidenceValid ? "text-xs text-muted-foreground" : "text-xs text-destructive"}>
          {evidenceValid
            ? "Reviewers see this link next to your request. Only http(s) links."
            : "Enter an http(s) link, or leave it blank."}
        </p>
      </div>

      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!canSave}>Submit request</FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}
