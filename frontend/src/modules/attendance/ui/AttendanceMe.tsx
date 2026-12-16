"use client";

// Attendance — "My attendance" tab (all roles). Month picker driving the
// /attendance/me summary + a calendar-style month grid plus the raw records.

import { useCallback, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { CalendarDays, Clock, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import { fmtDate, fmtMinutes, fmtTime, todayStr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { OtBadge } from "@/modules/attendance/ui/OtBadge";
import { StatChip } from "@/modules/attendance/ui/StatChip";
import { attStatusDot } from "@/modules/attendance/ui/attendance-colors";
import { recordsByDate } from "@/modules/attendance/ui/attendance-records";
import { monthGridCells, monthStr as toMonthStr, WEEKDAYS_MON } from "@/shared/utils/date-utils";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { cn } from "@/shared/utils/cn";

interface MeResponse {
  month: string;
  records: AttendanceRecordDTO[];
  summary: { present: number; late: number; absent: number; onLeave: number; halfDay: number; holiday: number; totalMinutes: number; overtimeMinutes: number };
}

// getDay() index → full weekday name (0=Sunday..6=Saturday), matching
// Tenant.weeklyOffDays numbering.
const WEEKDAY_NAMES = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"] as const;

// H1: per-cell status names for screen readers (month-grid dots are
// colour-only otherwise); same labels the legend below renders visually.
const STATUS_LABELS: Record<string, string> = {
  PRESENT: "Present",
  LATE: "Late",
  ABSENT: "Absent",
  ON_LEAVE: "On leave",
  HALF_DAY: "Half day",
  HOLIDAY: "Holiday",
};

interface TenantSettingsResponse {
  organization: { weeklyOffDays?: number[] };
}

// Audit: these columns capture only module imports (fmtDate/fmtTime/
// fmtMinutes/OtBadge/StatusBadge) — no state, props, or query data — so the
// definition is safe to hoist to module level.
const COLUMNS: Column<AttendanceRecordDTO>[] = [
  { key: "date", header: "Date", render: (r) => fmtDate(r.date) },
  { key: "checkIn", header: "Check-in", render: (r) => <span className="tabular-nums">{fmtTime(r.checkIn)}</span> },
  { key: "checkOut", header: "Check-out", render: (r) => <span className="tabular-nums">{fmtTime(r.checkOut)}</span> },
  { key: "worked", header: "Worked", render: (r) => fmtMinutes(r.workedMinutes) },
  { key: "ot", header: "Overtime", render: (r) => <OtBadge minutes={r.overtimeMinutes} /> },
  { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
];

const EMPTY_RECORDS: AttendanceRecordDTO[] = [];
const ROW_KEY = (r: AttendanceRecordDTO) => r.id;

export function MyAttendanceTab() {
  const [month, setMonth] = useState(toMonthStr());
  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["att", "me", month],
    queryFn: () => api.get<MeResponse>(`/api/v1/tenant/attendance/me?month=${month}`),
  });
  // Shared cache key with the settings page; falls back to Sunday-only
  // (the historical default) until the settings payload resolves.
  const { data: settingsData } = useQuery({
    queryKey: ["tenant-settings"],
    queryFn: () => api.get<TenantSettingsResponse>("/api/v1/tenant/settings"),
  });
  const weeklyOffDays = new Set(settingsData?.organization?.weeklyOffDays ?? [0]);

  const records = data?.records ?? EMPTY_RECORDS;
  const summary = data?.summary;
  const byDate = recordsByDate(records);
  const today = todayStr();
  const cells = monthGridCells(month);

  const sortedRows = useMemo(
    () => records.slice().sort((a, b) => (a.date < b.date ? 1 : -1)),
    [records],
  );
  const onRetry = useCallback(() => refetch(), [refetch]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1">
          <Label htmlFor="att-me-month" className="text-xs text-muted-foreground">Month</Label>
          <Input
            id="att-me-month"
            type="month"
            value={month}
            onChange={(e) => setMonth(e.target.value || toMonthStr())}
            className="h-9 w-44 bg-card max-sm:min-h-11"
            aria-label="Pick a month"
          />
        </div>
        <p className="text-xs text-muted-foreground">{records.length} days with records</p>
      </div>

      {/* B4: on query failure the table below carries the error; stats/grid
          stay hidden instead of rendering an empty-looking month. */}
      {!isError && (
        <>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-6">
        <StatChip label="Present" value={summary?.present ?? "—"} dot={attStatusDot("PRESENT")} />
        <StatChip label="Late" value={summary?.late ?? "—"} dot={attStatusDot("LATE")} />
        <StatChip label="Absent" value={summary?.absent ?? "—"} dot={attStatusDot("ABSENT")} />
        <StatChip label="On leave" value={summary?.onLeave ?? "—"} dot={attStatusDot("ON_LEAVE")} />
        <StatChip label="Total hours" value={fmtMinutes(summary?.totalMinutes ?? null)} hint="Worked this month" />
        <StatChip label="Overtime" value={fmtMinutes(summary?.overtimeMinutes ?? null)} hint="Beyond shift length" />
      </div>

      {/* Month grid — plain div cells, Monday-first */}
      <div className="rounded-lg border bg-card p-4 shadow-xs">
        <div className="mb-2 flex items-center gap-2 text-sm font-medium">
          <CalendarDays className="h-4 w-4 text-primary" aria-hidden="true" /> Month grid
        </div>
        <div className="grid grid-cols-7 gap-1.5">
          {WEEKDAYS_MON.map((d) => (
            <div key={d} className="pb-1 text-center text-xs font-semibold uppercase tracking-wide text-muted-foreground">
              {d}
            </div>
          ))}
          {cells.map((date, i) => {
            if (!date) return <div key={`blank-${i}`} className={cn("min-h-[64px] rounded-md bg-muted/20", isLoading && "animate-pulse")} />;
            const r = byDate.get(date);
            const isToday = date === today;
            const dayNum = Number(date.slice(8, 10));
            const dow = new Date(`${date}T00:00:00`).getDay();
            const isWeeklyOff = weeklyOffDays.has(dow);
            return (
              <div
                key={date}
                className={cn(
                  "min-h-[64px] rounded-md border p-1.5 max-sm:p-1",
                  isToday ? "border-primary ring-2 ring-primary/30" : "border-border",
                  r ? "bg-card" : "bg-muted/20",
                  isWeeklyOff && !r && "bg-muted/40",
                  isLoading && "animate-pulse"
                )}
              >
                <div className="flex items-center justify-between">
                  <span className={cn("text-xs font-semibold tabular-nums", isToday && "text-primary")}>{dayNum}</span>
                  {r && (
                    <>
                      <span aria-hidden="true" className="h-2 w-2 rounded-full" style={{ backgroundColor: attStatusDot(r.status) }} />
                      <span className="sr-only">{STATUS_LABELS[r.status] ?? r.status}</span>
                    </>
                  )}
                </div>
                {r ? (
                  <p className="mt-1 truncate text-xs tabular-nums text-muted-foreground">
                    {fmtTime(r.checkIn) !== "—" ? fmtTime(r.checkIn) : r.status === "ON_LEAVE" ? "On leave" : "No punch"}
                  </p>
                ) : (
                  isWeeklyOff && <p className="mt-1 hidden text-xs text-muted-foreground sm:block">{WEEKDAY_NAMES[dow]}</p>
                )}
              </div>
            );
          })}
        </div>
        <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-muted-foreground">
          {(["PRESENT", "LATE", "ABSENT", "ON_LEAVE"] as const).map((s) => (
            <span key={s} className="inline-flex items-center gap-1.5">
              <span className="h-2 w-2 rounded-full" style={{ backgroundColor: attStatusDot(s) }} />
              {STATUS_LABELS[s] ?? s}
            </span>
          ))}
        </div>
      </div>
        </>
      )}

      <div className="flex items-center gap-2 px-1 text-sm font-medium">
        <Clock className="h-4 w-4 text-muted-foreground" /> Daily records
      </div>
      <DataTable
        columns={COLUMNS}
        rows={sortedRows}
        loading={isLoading}
        error={isError}
        onRetry={onRetry}
        rowKey={ROW_KEY}
        compact
        emptyTitle="No records this month"
        emptyDescription="Punch records appear here as you check in and out."
      />

      {(summary?.overtimeMinutes ?? 0) > 0 && (
        <p className="flex items-center gap-2 px-1 text-xs text-muted-foreground">
          <TrendingUp className="h-3.5 w-3.5" /> {fmtMinutes(summary?.overtimeMinutes ?? 0)} overtime logged beyond your shift this month.
        </p>
      )}
    </div>
  );
}
