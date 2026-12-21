"use client";

// ESS — today-at-work check-in/out card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useEffect, useState } from "react";
import { LocateFixed, LogIn, LogOut, MapPin } from "lucide-react";
import { MutButton } from "@/components/shared/MutButton";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { useEssPunch } from "@/modules/employees/services/employee-ess-queries";
import { TodayShiftBlock } from "@/modules/attendance/ui/MySchedule";
import { isNetworkError } from "@/shared/utils/error-copy";
import { fmtDate, fmtMinutes, fmtTime, statusLabel, todayStr } from "@/shared/utils/format";
import {
  punchLocationNotice,
  punchMapLink,
  requestPunchLocation,
  type PunchGeoPayload,
} from "@/shared/utils/geolocation";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";

function PunchGeoLine({
  label,
  latitude,
  longitude,
  accuracyMeters,
}: {
  label: string;
  latitude?: number | null;
  longitude?: number | null;
  accuracyMeters?: number | null;
}) {
  if (latitude == null || longitude == null) return null;
  return (
    <p className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
      <MapPin className="h-3.5 w-3.5" aria-hidden="true" />
      <span>
        {label}
        {accuracyMeters != null ? ` (±${Math.round(accuracyMeters)} m)` : ""}
      </span>
      <a
        href={punchMapLink(latitude, longitude)}
        target="_blank"
        rel="noopener noreferrer"
        className="rounded-sm font-medium text-primary-strong underline-offset-2 outline-none hover:underline focus-visible:ring-2 focus-visible:ring-ring"
      >
        View map
      </a>
    </p>
  );
}

export function CheckInCard({ record }: { record: AttendanceRecordDTO | null }) {
  // spans 3/5 of the row when the leave balances card sits beside it
  const [now, setNow] = useState(() => Date.now());
  const [confirmCheckoutOpen, setConfirmCheckoutOpen] = useState(false);
  const [locating, setLocating] = useState<"check-in" | "check-out" | null>(null);
  const [locationNotice, setLocationNotice] = useState<string | null>(null);
  const live = Boolean(record?.checkIn && !record?.checkOut);

  useEffect(() => {
    if (!live) return;
    // The card displays elapsed MINUTES — a 1s interval re-rendered the
    // whole subtree 60x more often than the display can change.
    const timer = window.setInterval(() => setNow(Date.now()), 15_000);
    return () => window.clearInterval(timer);
  }, [live]);

  const mutation = useEssPunch();

  const elapsedMinutes = record?.checkIn
    ? Math.max(0, Math.floor((now - new Date(record.checkIn).getTime()) / 60000))
    : 0;

  // Location is best-effort: a denied/unsupported device still records the
  // punch (server stores null coordinates) and the card says why.
  async function punchWithLocation(action: "check-in" | "check-out") {
    setLocating(action);
    setLocationNotice(null);
    const result = await requestPunchLocation();
    setLocating(null);
    const location: PunchGeoPayload | null = result.status === "ok" ? result.location : null;
    if (result.status !== "ok") setLocationNotice(punchLocationNotice(result.status));
    await mutation.mutateAsync({ action, location });
  }

  return (
    <Card className="h-full rounded-lg border-primary/20 bg-gradient-to-br from-card via-card to-primary/[0.04] shadow-card">
      <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-3">
        <div>
          <CardTitle as="h2" className="text-sm font-semibold">Today at work</CardTitle>
          <p className="mt-1 text-xs text-muted-foreground">{fmtDate(todayStr())}</p>
        </div>
        {record && <StatusBadge value={record.status} />}
      </CardHeader>
      <CardContent>
        <TodayShiftBlock />
        {!record ? (
          <div className="flex flex-col items-start gap-3">
            <p className="text-sm text-muted-foreground">No check-in recorded today.</p>
            <MutButton
              size="lg"
              className="h-11 px-6 text-sm"
              loading={mutation.isPending || locating === "check-in"}
              onClick={() => {
                void punchWithLocation("check-in").catch(() => {});
              }}
            >
              <LogIn className="mr-2 h-4 w-4" aria-hidden="true" />{" "}
              {locating === "check-in" ? "Getting location…" : "Check in"}
            </MutButton>
          </div>
        ) : record.checkIn && !record.checkOut ? (
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div>
              <p className="flex items-center gap-2 text-xs text-muted-foreground">
                <span className="relative flex h-2 w-2 shrink-0" aria-hidden="true">
                  <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-success/75 motion-reduce:animate-none" />
                  <span className="relative inline-flex h-2 w-2 rounded-full bg-success" />
                </span>
                <span className="tabular-nums">Checked in at {fmtTime(record.checkIn)} · working</span>
              </p>
              {record.source && record.source !== "WEB" && (
                <p className="mt-0.5 text-xs text-muted-foreground">Punch source: {statusLabel(record.source)}</p>
              )}
              <p className="mt-1.5 font-display text-3xl font-semibold tabular-nums tracking-tight">{fmtMinutes(elapsedMinutes)}</p>
              <PunchGeoLine
                label="Check-in location"
                latitude={record.checkInLatitude}
                longitude={record.checkInLongitude}
                accuracyMeters={record.checkInAccuracyMeters}
              />
            </div>
            <MutButton size="lg" variant="outline" className="h-11 px-6 text-sm" loading={mutation.isPending} onClick={() => setConfirmCheckoutOpen(true)}>
              <LogOut className="mr-2 h-4 w-4" aria-hidden="true" /> Check out
            </MutButton>
          </div>
        ) : (
          <div className="flex flex-wrap items-center gap-x-6 gap-y-3">
            <div className="rounded-lg border border-border/80 bg-surface-sunken/50 px-4 py-2.5">
              <p className="text-2xs font-semibold uppercase tracking-wider text-muted-foreground">Worked today</p>
              <p className="mt-0.5 font-display text-xl font-semibold tabular-nums tracking-tight">{fmtMinutes(record.workedMinutes)}</p>
            </div>
            <div className="space-y-0.5 text-sm text-muted-foreground tabular-nums">
              <p>In <span className="font-medium text-foreground">{fmtTime(record.checkIn)}</span></p>
              <p>Out <span className="font-medium text-foreground">{fmtTime(record.checkOut)}</span></p>
            </div>
            <div className="flex flex-col gap-1 text-xs tabular-nums">
              {record.lateMinutes > 0 && <span className="rounded-full bg-warning-subtle px-2 py-0.5 font-medium text-warning-foreground dark:text-warning">Late by {record.lateMinutes}m</span>}
              {record.overtimeMinutes > 0 && <span className="rounded-full bg-success-subtle px-2 py-0.5 font-medium text-success">Overtime {record.overtimeMinutes}m</span>}
            </div>
            {(record.source && record.source !== "WEB") || record.checkInLatitude != null || record.checkOutLatitude != null ? (
              <div className="basis-full space-y-1">
                {record.source && record.source !== "WEB" && (
                  <p className="text-xs text-muted-foreground">Punch source: {statusLabel(record.source)}</p>
                )}
                <PunchGeoLine
                  label="In location"
                  latitude={record.checkInLatitude}
                  longitude={record.checkInLongitude}
                  accuracyMeters={record.checkInAccuracyMeters}
                />
                <PunchGeoLine
                  label="Out location"
                  latitude={record.checkOutLatitude}
                  longitude={record.checkOutLongitude}
                  accuracyMeters={record.checkOutAccuracyMeters}
                />
              </div>
            ) : null}
          </div>
        )}
        {locating && (
          <p role="status" className="mt-3 flex items-center gap-2 text-xs text-muted-foreground">
            <LocateFixed className="h-3.5 w-3.5 animate-pulse motion-reduce:animate-none" aria-hidden="true" />
            Getting your location…
          </p>
        )}
        {locationNotice && (
          <p role="status" className="mt-3 text-xs text-muted-foreground">
            {locationNotice}
          </p>
        )}
        {mutation.isError && (
          <div
            role="alert"
            className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-lg border border-destructive/30 bg-destructive/5 px-3 py-2 text-xs text-foreground"
          >
            <span>
              {isNetworkError(mutation.error)
                ? "Couldn't reach the server — check your connection and tap retry."
                : mutation.error instanceof Error
                  ? mutation.error.message
                  : "Couldn't record attendance."}
            </span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="h-8"
              disabled={mutation.isPending}
              onClick={() => mutation.mutate(mutation.variables ?? { action: "check-in", location: null })}
            >
              Try again
            </Button>
          </div>
        )}
      </CardContent>
      <ConfirmDialog
        open={confirmCheckoutOpen}
        onOpenChange={setConfirmCheckoutOpen}
        title="Check out now?"
        description={
          record?.checkIn
            ? `You've worked ${fmtMinutes(elapsedMinutes)} since checking in at ${fmtTime(record.checkIn)}. Check out only when you're done for the day.`
            : "Record your check-out for today?"
        }
        confirmLabel="Check out"
        onConfirm={async () => {
          try {
            await punchWithLocation("check-out");
          } catch {
            // mutation.onError surfaces the server message via toast.
          }
        }}
      />
    </Card>
  );
}
