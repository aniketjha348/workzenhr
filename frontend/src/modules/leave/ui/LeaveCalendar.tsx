"use client";

// Leave — "Team calendar" tab (leave:read_all). Month navigation over the
// /leave/calendar payload: holidays in teal, approved leaves as colored
// initials chips (max 3 + "+N" overflow), today ringed.


import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { initials, todayStr } from "@/shared/utils/format";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { cn } from "@/shared/utils/cn";
import { monthGridCells, monthLabel, monthStr as toMonthStr, shiftMonth, WEEKDAYS_MON } from "@/shared/utils/date-utils";
import { leaveColorText } from "./leave-colors";

interface CalendarDay {
  date: string;
  holidays: { name: string }[];
  // Backend CalendarLeaveDTO carries no days/halfDay today (verified); the
  // optional flag lets the chip mark ½-day entries if the service adds it.
  leaves: { employeeName: string; leaveTypeName: string; colorKey: string; halfDay?: boolean | null }[];
}

export function LeaveCalendarTab() {
  // URL Batch 3: ?month=YYYY-MM (current month stripped; garbage months
  // narrow to the current month WITHOUT write-back).
  const currentMonth = toMonthStr();
  const [monthParam, setMonth] = useUrlString("month", currentMonth);
  const month = /^\d{4}-(0[1-9]|1[0-2])$/.test(monthParam) ? monthParam : currentMonth;

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["leave", "calendar", month],
    queryFn: () => api.get<{ month: string; days: CalendarDay[] }>(`/api/v1/tenant/leave/calendar?month=${month}`),
    placeholderData: keepPreviousData,
  });

  // Tenant weekly-off days (shared cache key with the settings page) —
  // cosmetic shading only; defaults to Sunday until settings resolve.
  const { data: settingsData } = useQuery({
    queryKey: ["tenant-settings"],
    queryFn: () => api.get<{ organization: { weeklyOffDays?: number[] } }>("/api/v1/tenant/settings"),
  });
  const weeklyOffDays = new Set(settingsData?.organization?.weeklyOffDays ?? [0]);

  const byDate = new Map((data?.days ?? []).map((d) => [d.date, d]));
  const cells = monthGridCells(month);
  const today = todayStr();

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-1">
          <Button variant="outline" size="icon" className="h-8 w-8" aria-label="Previous month" onClick={() => setMonth(shiftMonth(month, -1))}>
            <ChevronLeft className="h-4 w-4" />
          </Button>
          <Button variant="outline" size="icon" className="h-8 w-8" aria-label="Next month" onClick={() => setMonth(shiftMonth(month, 1))}>
            <ChevronRight className="h-4 w-4" />
          </Button>
        </div>
        <p className="text-sm font-semibold">{monthLabel(month)}</p>
        <Button variant="ghost" size="sm" onClick={() => setMonth(toMonthStr())}>
          Today
        </Button>
      </div>

      <div className="overflow-x-auto rounded-lg border bg-card p-3 shadow-xs sm:p-4">
        <div className="grid min-w-[640px] grid-cols-7 gap-1.5">
          {WEEKDAYS_MON.map((d) => (
            <div key={d} className="pb-1 text-center text-xs font-semibold uppercase tracking-wide text-muted-foreground">
              {d}
            </div>
          ))}
          {cells.map((date, i) => {
            if (!date) return <div key={`blank-${i}`} className="min-h-[88px] rounded-md bg-muted/20" />;
            const day = byDate.get(date);
            const leaves = day?.leaves ?? [];
            const holidays = day?.holidays ?? [];
            const isToday = date === today;
            const isWeeklyOff = weeklyOffDays.has(new Date(`${date}T00:00:00`).getDay());
            return (
              <div
                key={date}
                className={cn(
                  "min-h-[88px] rounded-md border p-1.5",
                  isToday ? "border-primary ring-2 ring-primary/30" : "border-border",
                  isWeeklyOff && !holidays.length && "bg-muted/30"
                )}
              >
                <div className="flex items-center justify-between">
                  <span className={cn("text-xs font-semibold tabular-nums", isToday ? "text-primary" : isWeeklyOff && "text-muted-foreground")}>
                    {Number(date.slice(8, 10))}
                  </span>
                  {holidays.length > 0 && (
                    <span className="h-2 w-2 rounded-full bg-info" aria-hidden="true" title={holidays.map((h) => h.name).join(", ")} />
                  )}
                </div>
                {holidays.map((h) => (
                  <p key={h.name} className="mt-0.5 truncate text-xs font-medium text-info dark:text-info">
                    {h.name}
                  </p>
                ))}
                <div className="mt-1 space-y-1">
                  {leaves.slice(0, 3).map((l, idx) => (
                    <span
                      key={`${date}-${l.employeeName}-${idx}`}
                      title={`${l.employeeName} — ${l.leaveTypeName}${l.halfDay ? " (half day)" : ""}`}
                      className="inline-flex max-w-full items-center rounded px-1.5 py-0.5 text-xs font-semibold text-white"
                      style={{ backgroundColor: leaveColorText(l.colorKey) }}
                    >
                      <span className="truncate" aria-hidden="true">{initials(l.employeeName)}</span>
                      {l.halfDay && <span className="ml-0.5 shrink-0" aria-hidden="true">½</span>}
                      <span className="sr-only">{l.employeeName} — {l.leaveTypeName}{l.halfDay ? " (half day)" : ""}</span>
                    </span>
                  ))}
                  {leaves.length > 3 && (
                    <span className="inline-flex items-center rounded bg-muted px-1.5 py-0.5 text-xs font-semibold text-muted-foreground">
                      +{leaves.length - 3}
                    </span>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </div>

      {isError ? (
        <InlineErrorMessage message={error?.message ?? "Couldn't load the calendar."} error={error} onRetry={() => void refetch()} />
      ) : isLoading ? (
        <>
          <p className="sr-only" role="status">Loading calendar…</p>
          <div className="grid gap-1.5 sm:grid-cols-3">
            {Array.from({ length: 3 }).map((_, i) => (
              <Skeleton key={i} className="h-24" />
            ))}
          </div>
        </>
      ) : null}

      <p className="px-1 text-xs text-muted-foreground">
        Approved leaves only — colored chips carry the requester&apos;s initials in their leave-type color. Teal dots mark holidays.
      </p>
    </div>
  );
}
