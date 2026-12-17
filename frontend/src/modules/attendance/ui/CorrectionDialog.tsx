"use client";

// Attendance punch-correction request dialog. Opens either pre-targeted on a
// record row (Today / Records / My attendance) or free-form from the
// Corrections tab, where the user first picks one of their own recent records.

import { useMemo, useState } from "react";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import { fmtDate } from "@/shared/utils/format";
import { timeInputValue } from "@/shared/utils/date-utils";
import { buildCorrectionBody } from "@/modules/attendance/ui/correction-payload";
import { useOwnRecentRecords, useSubmitCorrectionRequest } from "@/modules/attendance/services/att-queries";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

export function CorrectionDialog({
  open,
  onOpenChange,
  record,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Pre-selected record (row menu). When null the user picks one of their own. */
  record?: AttendanceRecordDTO | null;
}) {
  const [selectedId, setSelectedId] = useState<string>("");
  const [checkIn, setCheckIn] = useState("");
  const [checkOut, setCheckOut] = useState("");
  const [reason, setReason] = useState("");

  // Own recent records (server self-scopes the list endpoint).
  const { data: ownRecords, isLoading: ownLoading, isError: ownError, refetch: refetchOwn } = useOwnRecentRecords({
    enabled: open && !record,
  });

  const options = useMemo(
    () => (ownRecords?.rows ?? []).slice().sort((a, b) => (a.date < b.date ? 1 : -1)),
    [ownRecords]
  );

  const selected = record ?? options.find((r) => r.id === selectedId) ?? null;

  // Reset whenever the dialog opens / the targeted record changes (render-phase
  // re-seed — the guarded pattern from the React docs, no cascading effects).
  const seedKey = open ? (record?.id ?? "pick") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  // Dirty baseline for the discard guard: the seeded values as of open.
  const [baseline, setBaseline] = useState("");
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const seededValues = {
        selectedId: record?.id ?? "",
        checkIn: timeInputValue(record?.checkIn ?? null),
        checkOut: timeInputValue(record?.checkOut ?? null),
        reason: "",
      };
      setSelectedId(seededValues.selectedId);
      setCheckIn(seededValues.checkIn);
      setCheckOut(seededValues.checkOut);
      setReason(seededValues.reason);
      setBaseline(JSON.stringify(seededValues));
    }
  }
  const dirty =
    baseline !== "" && JSON.stringify({ selectedId, checkIn, checkOut, reason }) !== baseline;

  const mutation = useSubmitCorrectionRequest({ onSuccess: () => onOpenChange(false) });

  const canSave = !!selected && reason.trim().length >= 3 && (!!checkIn || !!checkOut);

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Request a punch correction"
      description="Your manager or HR reviews the request. Approved times replace the punches on the record."
      maxWidth="lg"
      dirty={dirty}
      submitting={mutation.isPending}
      onSubmit={() => {
        if (!canSave || mutation.isPending || !selected) return;
        // Anchors each time to the date the record already stores for that
        // punch and lets the server normalize overnight pairs (see
        // ./correction-payload).
        mutation.mutate(buildCorrectionBody(selected, checkIn, checkOut, reason));
      }}
    >
          {record ? (
            <div className="rounded-md border bg-muted/40 px-3 py-2 text-sm">
              <span className="font-medium">{fmtDate(record.date)}</span>
              <span className="text-muted-foreground">
                {" "}· current punches {timeInputValue(record.checkIn) || "—"} – {timeInputValue(record.checkOut) || "—"}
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
          <FormDialog.Footer>
            <FormDialog.Cancel />
            <FormDialog.Submit disabled={!canSave}>Submit request</FormDialog.Submit>
          </FormDialog.Footer>
    </FormDialog>
  );
}
