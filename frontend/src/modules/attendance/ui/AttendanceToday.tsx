"use client";

// Attendance — "Today" tab (attendance:read_all). Live board of today's
// punches with status chips; auto-refreshes every 60 seconds.

import { useMemo, useState } from "react";
import { AlertTriangle, MoreHorizontal } from "lucide-react";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import { useAutoCheckoutRecord, useTodayBoard, useTodaySummary } from "@/modules/attendance/services/att-queries";
import { fmtTime, fmtMinutes, todayStr } from "@/shared/utils/format";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { attendanceExceptions } from "@/modules/attendance/ui/attendance-insights";
import { PeriodLockBanner } from "@/modules/attendance/ui/PeriodLockBanner";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { AttendanceStatusBadge } from "@/components/shared/AttendanceStatusBadge";
import { AttendanceStatsGrid } from "@/components/shared/AttendanceStatsGrid";
import { AttendanceDateNavigator } from "@/components/shared/AttendanceDateNavigator";
import { useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { CorrectionChip } from "@/modules/attendance/ui/CorrectionChip";
import { OtBadge } from "@/modules/attendance/ui/OtBadge";
import { attStatusBadge } from "@/modules/attendance/ui/attendance-colors";
import { addDays } from "@/shared/utils/date-utils";
import { CorrectionDialog } from "./CorrectionDialog";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Segmented } from "@/components/shared/SegmentedTabs";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

const COLUMNS: Column<AttendanceRecordDTO>[] = [
  {
    key: "employeeName",
    header: "Employee",
    sortable: true,
    render: (r) => (
      <div className="flex items-center gap-2.5">
        <UserAvatar name={r.employeeName} className="h-7 w-7" />
        <span className="font-medium">{r.employeeName || "Unnamed employee"}</span>
      </div>
    ),
  },
  { key: "employeeCode", header: "Code", className: "text-muted-foreground" },
  { key: "checkIn", header: "Check-in", sortable: true, render: (r) => <span className="tabular-nums">{fmtTime(r.checkIn)}</span> },
  { key: "checkOut", header: "Check-out", render: (r) => <span className="tabular-nums">{fmtTime(r.checkOut)}</span> },
  { key: "workedMinutes", header: "Worked", sortable: true, render: (r) => fmtMinutes(r.workedMinutes) },
  { key: "ot", header: "Overtime", render: (r) => <OtBadge minutes={r.overtimeMinutes} /> },
  { key: "status", header: "Status", sortable: true, render: (r) => <AttendanceStatusBadge status={attStatusBadge(r.status)} size="sm" animated={false} /> },
  {
    key: "correction",
    header: "Correction",
    render: (r) => (r.correctionStatus === "PENDING" ? <CorrectionChip /> : <span className="text-muted-foreground">—</span>),
  },
];

// URL Batch 3: strict YYYY-MM-DD calendar-date check for the seeded
// ?date= param — garbage falls back to today WITHOUT write-back.
function isDateParam(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split("-").map(Number);
  const date = new Date(y, m - 1, d);
  return date.getFullYear() === y && date.getMonth() === m - 1 && date.getDate() === d;
}

const BOARD_PAGE_SIZE = 50;
const EMPTY_ROWS: AttendanceRecordDTO[] = [];
const ROW_KEY = (r: AttendanceRecordDTO) => r.id;

export function TodayTab() {
  const myEmployeeId = useTenantSession()?.user.employeeId ?? null;
  const canManageShifts = hasPerm(usePermissions(), "attendance:manage_shifts");
  const [correctionRecord, setCorrectionRecord] = useState<AttendanceRecordDTO | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);

  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");

  // URL Batch 3: ?date= seeds the board date; user can also pick a date in-page.
  const [dateParam, setDateParam] = useUrlString("date", todayStr());
  const today = isDateParam(dateParam) ? dateParam : todayStr();
  // Server-side paging: the board used to fetch only the first 100 rows and
  // silently hide the rest on larger tenants (the chip counts were already
  // whole-tenant via the summary endpoint, so the board contradicted them).
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const { data, isLoading, isError, error, refetch, isFetching } = useTodayBoard(today, page);

  // Counts come from the summary endpoint (all of today's records), not the
  // first 100 rows of the board — tenants with >100 punches got understated
  // chips. Falls back to row counts while the summary loads.
  const { data: summaryData, isError: summaryIsError, refetch: refetchSummary } = useTodaySummary(today);

  const rows = useMemo(() => data?.rows ?? EMPTY_ROWS, [data]);
  const filteredRows = useMemo(() => {
    const q = search.trim().toLowerCase();
    return rows.filter((r) => {
      if (statusFilter !== "ALL" && r.status !== statusFilter) return false;
      if (!q) return true;
      return (
        (r.employeeName ?? "").toLowerCase().includes(q) ||
        (r.employeeCode ?? "").toLowerCase().includes(q)
      );
    });
  }, [rows, search, statusFilter]);

  // Audit: the actions column captures `myEmployeeId` (reactive session id)
  // plus `setCorrectionRecord`/`setDialogOpen`, which are React state setters
  // with stable identity across renders — so `myEmployeeId` is the only dep.
  const columns = useMemo<Column<AttendanceRecordDTO>[]>(
    () => [
      ...COLUMNS,
      {
        key: "actions",
        header: "",
        className: "w-10",
        render: (r) =>
          r.employeeId === myEmployeeId ? (
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="ghost" size="icon" className="h-8 w-8" aria-label={`Row actions for ${r.employeeName}`} onClick={(e) => e.stopPropagation()}>
                  <MoreHorizontal className="h-4 w-4" aria-hidden="true" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                <DropdownMenuItem
                  onClick={() => {
                    setCorrectionRecord(r);
                    setDialogOpen(true);
                  }}
                >
                  Request correction
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          ) : (
            <span />
          ),
      },
    ],
    [myEmployeeId],
  );
  const counts = useMemo(() => {
    if (summaryData?.totals) return summaryData.totals;
    const by = (s: string) => rows.filter((r) => r.status === s).length;
    return { present: by("PRESENT"), late: by("LATE"), absent: by("ABSENT"), onLeave: by("ON_LEAVE") };
  }, [rows, summaryData]);

  // Missed-punch exceptions on the loaded board page: open check-ins and
  // check-outs without a check-in. A server-side exception filter is not
  // available yet, so the list is explicitly page-scoped.
  const exceptions = useMemo(() => attendanceExceptions(rows), [rows]);
  const autoCheckout = useAutoCheckoutRecord();

  return (
    <div className="space-y-4">
      <AttendanceStatsGrid
        stats={{
          total: counts.present + counts.late + counts.absent + counts.onLeave,
          present: counts.present,
          absent: counts.absent,
          late: counts.late,
          onLeave: counts.onLeave,
          rate:
            counts.present + counts.late + counts.absent + counts.onLeave > 0
              ? (counts.present / (counts.present + counts.late + counts.absent + counts.onLeave)) * 100
              : 0,
        }}
      />

      <div className="flex flex-wrap items-center justify-between gap-3 px-1">
        <div className="flex flex-wrap items-center gap-2">
          <Input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search employee or code…"
            aria-label="Filter employees on this board"
            className="h-9 w-56 max-w-full bg-card"
          />
          <Segmented
            value={statusFilter}
            onChange={setStatusFilter}
            options={[
              { value: "ALL", label: "All" },
              { value: "PRESENT", label: "Present" },
              { value: "LATE", label: "Late" },
              { value: "ABSENT", label: "Absent" },
              { value: "ON_LEAVE", label: "On leave" },
            ]}
          />
          <AttendanceDateNavigator
            date={today}
            ariaLabel="Board date"
            maxDate={todayStr()}
            disableForward={today >= todayStr()}
            onChange={(value) => setDateParam(value || todayStr())}
            onNavigate={(days) => setDateParam(addDays(today, days))}
          />
        </div>
        <div className="flex items-center gap-2">
          <p className="text-xs text-muted-foreground">
            {filteredRows.length} of {data?.total ?? rows.length} records
            {isFetching && !isLoading ? " · Refreshing…" : ""}
          </p>
          <Button type="button" variant="outline" size="sm" onClick={() => refetch()} disabled={isFetching}>
            Refresh
          </Button>
        </div>
      </div>

      {summaryIsError && (
        <div role="status" className="flex items-center justify-between gap-2 text-xs text-muted-foreground">
          <span>Summary unavailable — counts shown from board rows.</span>
          <Button type="button" variant="link" size="sm" data-compact="" className="h-auto p-0 text-xs" onClick={() => void refetchSummary()}>
            Retry
          </Button>
        </div>
      )}

      <PeriodLockBanner from={today} to={today} />

      {exceptions.length > 0 && (
        <section
          aria-labelledby="att-exceptions"
          className="rounded-lg border border-warning/40 bg-warning-subtle/40 p-4"
        >
          <div className="flex items-center gap-2">
            <AlertTriangle className="h-4 w-4 text-warning" aria-hidden="true" />
            <h3 id="att-exceptions" className="text-sm font-semibold">
              Exceptions to review
              <span className="ml-1.5 font-normal text-muted-foreground">({exceptions.length})</span>
            </h3>
          </div>
          <p className="mt-0.5 text-xs text-muted-foreground">
            Missed punches on this page of the board. Close open sessions or ask the employee for a correction.
          </p>
          <ul className="mt-3 divide-y rounded-md border bg-card">
            {exceptions.map((exception) => {
              const r = exception.record;
              const canAuto = canManageShifts && exception.kind === "MISSING_CHECK_OUT";
              const busy = autoCheckout.isPending && autoCheckout.variables?.id === r.id;
              return (
                <li key={`${r.id}-${exception.kind}`} className="flex flex-wrap items-center gap-2 px-3 py-2">
                  <UserAvatar name={r.employeeName} className="h-6 w-6" />
                  <span className="text-sm font-medium">{r.employeeName}</span>
                  <span className="text-xs text-muted-foreground">{r.employeeCode}</span>
                  <span className="rounded-full border border-warning/40 bg-warning-subtle px-2 py-0.5 text-2xs font-medium text-warning">
                    {exception.label}
                  </span>
                  <span className="text-xs tabular-nums text-muted-foreground">
                    in {fmtTime(r.checkIn)} · out {fmtTime(r.checkOut)}
                  </span>
                  {canAuto && (
                    <Button
                      variant="outline"
                      size="sm"
                      className="ml-auto h-7"
                      disabled={busy}
                      onClick={() => autoCheckout.mutate({ id: r.id, date: r.date })}
                    >
                      {busy ? "Closing…" : "Auto check-out"}
                    </Button>
                  )}
                </li>
              );
            })}
          </ul>
        </section>
      )}

      {isError ? (
        <InlineErrorMessage message={(error as Error).message} error={error} onRetry={() => void refetch()} />
      ) : (
        <DataTable
          columns={columns}
          rows={filteredRows}
          loading={isLoading}
          rowKey={ROW_KEY}
          compact
          page={page}
          total={data?.total}
          pageSize={BOARD_PAGE_SIZE}
          onPageChange={setPage}
          emptyTitle="No attendance records today"
          emptyDescription="Records appear once employees check in or the nightly sync marks absentees."
        />
      )}

      <CorrectionDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        record={correctionRecord}
      />
    </div>
  );
}
