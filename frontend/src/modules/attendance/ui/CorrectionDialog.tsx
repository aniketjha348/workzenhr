"use client";

// Attendance punch-correction request dialog. Opens either pre-targeted on a
// record row (Today / Records / My attendance) or free-form from the
// Corrections tab, where the user first picks one of their own recent records.

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import { fmtDate, todayStr } from "@/shared/utils/format";
import { addDays, timeInputValue } from "@/shared/utils/date-utils";
import { buildCorrectionBody } from "@/modules/attendance/ui/correction-payload";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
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
  const qc = useQueryClient();
  const [selectedId, setSelectedId] = useState<string>("");
  const [checkIn, setCheckIn] = useState("");
  const [checkOut, setCheckOut] = useState("");
  const [reason, setReason] = useState("");

  // Own recent records (server self-scopes the list endpoint).
  const { data: ownRecords, isLoading: ownLoading, isError: ownError, refetch: refetchOwn } = useQuery({
    queryKey: ["att", "own-recent"],
    queryFn: () =>
      api.get<ListResponse<AttendanceRecordDTO>>(
        `/api/v1/tenant/attendance?from=${addDays(todayStr(), -30)}&to=${todayStr()}&pageSize=60`
      ),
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
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setSelectedId(record?.id ?? "");
      setCheckIn(timeInputValue(record?.checkIn ?? null));
      setCheckOut(timeInputValue(record?.checkOut ?? null));
      setReason("");
    }
  }

  const mutation = useMutation({
    mutationFn: () => {
      if (!selected) throw new Error("Pick an attendance record first.");
      if (!checkIn && !checkOut) throw new Error("Enter at least one corrected punch time.");
      // Anchors each time to the date the record already stores for that
      // punch and lets the server normalize overnight pairs (see
      // ./correction-payload).
      const body = buildCorrectionBody(selected, checkIn, checkOut, reason);
      return api.post("/api/v1/tenant/attendance/corrections", body);
    },
    onSuccess: () => {
      toast.success("Correction request submitted for review.");
      onOpenChange(false);
      qc.invalidateQueries({ queryKey: ["att"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const canSave = !!selected && reason.trim().length >= 3 && (!!checkIn || !!checkOut);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Request a punch correction</DialogTitle>
          <DialogDescription>
            Your manager or HR reviews the request. Approved times replace the punches on the record.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          {record ? (
            <div className="rounded-md border bg-muted/40 px-3 py-2 text-sm">
              <span className="font-medium">{fmtDate(record.date)}</span>
              <span className="text-muted-foreground">
                {" "}· current punches {timeInputValue(record.checkIn) || "—"} – {timeInputValue(record.checkOut) || "—"}
              </span>
            </div>
          ) : (
            <div className="space-y-1.5">
              <Label htmlFor="correction-record">Attendance record</Label>
              <Select value={selectedId} onValueChange={setSelectedId}>
                <SelectTrigger id="correction-record" className="w-full">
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
            <Label htmlFor="correction-reason">Reason</Label>
            <Textarea
              id="correction-reason"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="e.g. Forgot to check out — left at 18:40 after the release."
              rows={3}
            />
            <p className="text-xs text-muted-foreground">At least 3 characters. At least one corrected time is required.</p>
          </div>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!canSave} onClick={() => mutation.mutate()}>
            Submit request
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
