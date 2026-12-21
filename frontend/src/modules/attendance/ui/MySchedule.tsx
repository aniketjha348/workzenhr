"use client";

// Employee self-service shift schedule (#66).
//
// `TodayShiftBlock` is the compact "Today's shift" strip inside the ESS
// check-in card; `MyScheduleTab` is the employee-facing Attendance tab with a
// two-week week strip and a day-by-day list. Both read GET
// /attendance/my-schedule: the server resolves the assigned shift from
// effective-dated assignments (never inferred from punches), and reports
// SHIFT / WEEKLY_OFF / HOLIDAY / UNASSIGNED explicitly. Manager scheduling
// stays in the permission-gated Shifts tab.

import { CalendarClock, CalendarOff, Palmtree, CircleSlash } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { useMySchedule } from "@/modules/attendance/services/att-queries";
import type { MyScheduleDayDTO, MyScheduleState } from "@/modules/attendance/services/att-api";
import { fmtDate } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";

const DAY_LABELS: Record<MyScheduleState, string> = {
  SHIFT: "Shift",
  WEEKLY_OFF: "Weekly off",
  HOLIDAY: "Holiday",
  UNASSIGNED: "Not scheduled",
};

/** 480 -> "8h", 510 -> "8h 30m". */
export function fmtShiftDuration(minutes: number): string {
  if (!Number.isFinite(minutes) || minutes <= 0) return "0h";
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${m}m`;
  return m === 0 ? `${h}h` : `${h}h ${m}m`;
}

function weekdayShort(isoDate: string): string {
  const [y, m, d] = isoDate.split("-").map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.toLocaleDateString("en-IN", { weekday: "short", timeZone: "UTC" });
}

function dayNumber(isoDate: string): string {
  return isoDate.slice(8, 10);
}

/** One-line summary of a schedule day for the detailed list. */
export function describeScheduleDay(day: MyScheduleDayDTO): string {
  switch (day.state) {
    case "SHIFT":
      return day.shift
        ? `${day.shift.name} · ${day.shift.startTime}–${day.shift.endTime}${day.shift.overnight ? " (next day)" : ""} · ${fmtShiftDuration(day.shift.expectedMinutes)}`
        : "Shift";
    case "WEEKLY_OFF":
      return "Weekly off";
    case "HOLIDAY":
      return day.holidayName ? `Holiday · ${day.holidayName}` : "Holiday";
    default:
      return "Not scheduled";
  }
}

function StateIcon({ state, className }: { state: MyScheduleState; className?: string }) {
  if (state === "SHIFT") return <CalendarClock className={className} aria-hidden="true" />;
  if (state === "HOLIDAY") return <Palmtree className={className} aria-hidden="true" />;
  if (state === "WEEKLY_OFF") return <CalendarOff className={className} aria-hidden="true" />;
  return <CircleSlash className={className} aria-hidden="true" />;
}

const STATE_TILE_TONE: Record<MyScheduleState, string> = {
  SHIFT: "border-primary/30 bg-primary/5 text-foreground",
  WEEKLY_OFF: "border-border bg-muted/50 text-muted-foreground",
  HOLIDAY: "border-success/30 bg-success-subtle text-success",
  UNASSIGNED: "border-dashed bg-card text-muted-foreground",
};

/**
 * Compact "Today's shift" block for the workday card. Uses the same query key
 * as the schedule tab so both share one cached schedule request.
 */
export function TodayShiftBlock() {
  const query = useMySchedule();
  if (query.isLoading) {
    return <Skeleton className="mt-3 h-11 w-full rounded-md" />;
  }
  if (query.isError) {
    // Schedule is additive context: a failure must never block check-in/out.
    return <p className="mt-3 text-xs text-muted-foreground">Today&apos;s shift isn&apos;t available right now.</p>;
  }
  const today = query.data?.today;
  const day = query.data?.days.find((d) => d.date === today) ?? null;
  if (!day) return null;

  const tone =
    day.state === "SHIFT"
      ? "border-primary/25 bg-primary/5"
      : day.state === "HOLIDAY"
        ? "border-success/25 bg-success-subtle"
        : "border-border bg-muted/40";

  return (
    <div className={cn("mt-3 flex flex-wrap items-center gap-x-2 gap-y-1 rounded-lg border px-3 py-2 text-xs", tone)}>
      <StateIcon state={day.state} className="h-3.5 w-3.5 shrink-0 text-muted-foreground" />
      <span className="font-semibold uppercase tracking-wide text-muted-foreground">Today&apos;s shift</span>
      <span className="text-foreground">{describeScheduleDay(day)}</span>
      {day.state === "SHIFT" && day.shift && day.shift.breakMinutes > 0 && (
        <span className="text-muted-foreground">· {day.shift.breakMinutes}m break</span>
      )}
      {day.state === "SHIFT" && day.shiftChanged && (
        <Badge variant="outline" className="text-2xs">Shift changed</Badge>
      )}
    </div>
  );
}

/** Employee-facing "My schedule" tab: week strip + detailed list of days. */
export function MyScheduleTab() {
  const query = useMySchedule();
  const days = query.data?.days ?? [];
  const today = query.data?.today ?? "";
  const weeks: MyScheduleDayDTO[][] = [];
  for (let i = 0; i < days.length; i += 7) weeks.push(days.slice(i, i + 7));

  return (
    <Card>
      <CardHeader className="pb-3">
        <CardTitle as="h2" className="text-sm font-semibold">My schedule</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">
          Your assigned shift for the next two weeks. Times are in your workspace timezone
          {query.data?.timezone ? ` (${query.data.timezone})` : ""}.
        </p>
      </CardHeader>
      <CardContent className="space-y-4">
        {query.isLoading ? (
          <div className="space-y-2" aria-hidden="true">
            <Skeleton className="h-20 w-full" />
            <Skeleton className="h-40 w-full" />
          </div>
        ) : query.isError ? (
          <InlineErrorMessage
            message={query.error instanceof Error ? query.error.message : "Could not load your schedule."}
            error={query.error}
            onRetry={() => void query.refetch()}
          />
        ) : days.length === 0 ? (
          <EmptyState title="No schedule to show yet." description="Your schedule appears once a shift is assigned." className="py-6" />
        ) : (
          <>
            <div className="space-y-1.5" aria-label="Two-week calendar strip">
              {weeks.map((week) => (
                <div key={week[0].date} className="grid grid-cols-7 gap-1">
                  {week.map((day) => {
                    const isToday = day.date === today;
                    return (
                      <div
                        key={day.date}
                        aria-current={isToday ? "date" : undefined}
                        aria-label={`${fmtDate(day.date)}: ${describeScheduleDay(day)}`}
                        className={cn(
                          "flex min-w-0 flex-col items-center gap-0.5 rounded-md border px-0.5 py-1.5 text-center",
                          STATE_TILE_TONE[day.state],
                          isToday && "ring-2 ring-primary/60"
                        )}
                      >
                        <span className="text-2xs uppercase text-muted-foreground">{weekdayShort(day.date)}</span>
                        <span className="text-sm font-semibold tabular-nums">{dayNumber(day.date)}</span>
                        <span className="truncate text-2xs font-medium" title={DAY_LABELS[day.state]}>
                          {day.state === "SHIFT" ? "Shift" : day.state === "WEEKLY_OFF" ? "Off" : day.state === "HOLIDAY" ? "Hol." : "—"}
                        </span>
                        {day.shiftChanged && (
                          <span className="text-2xs text-primary-strong" aria-hidden="true">•</span>
                        )}
                      </div>
                    );
                  })}
                </div>
              ))}
            </div>

            <ul className="divide-y rounded-lg border">
              {days.map((day) => (
                <li key={day.date} className="flex items-center gap-3 px-3 py-2 text-sm">
                  <span className={cn("flex h-7 w-7 shrink-0 items-center justify-center rounded-full border", STATE_TILE_TONE[day.state])}>
                    <StateIcon state={day.state} className="h-3.5 w-3.5" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-medium">{fmtDate(day.date)}</p>
                    <p className="truncate text-xs text-muted-foreground">{describeScheduleDay(day)}</p>
                  </div>
                  {day.date === today && <Badge variant="secondary" className="text-2xs">Today</Badge>}
                  {day.state === "SHIFT" && day.shiftChanged && (
                    <Badge variant="outline" className="text-2xs">Shift changed</Badge>
                  )}
                </li>
              ))}
            </ul>
            {query.isFetching && (
              <p className="text-xs text-muted-foreground" role="status">Refreshing schedule…</p>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}
